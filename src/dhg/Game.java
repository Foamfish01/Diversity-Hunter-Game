package dhg;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.protocol.game.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.*;
import static dhg.Match.Team.*;

public final class Game {
    private static final Map<MinecraftServer, Game> GAMES = new ConcurrentHashMap<>();
    public static Game get(MinecraftServer server) { return GAMES.computeIfAbsent(server, Game::new); }
    public static Game of(ServerPlayer p) { return get(p.level().getServer()); }
    public static void stop(MinecraftServer server) {
        Game game = GAMES.remove(server);
        if (game != null && game.match.running()) game.finish(Match.Result.CANCELLED);
    }
    final MinecraftServer server;
    final Match match = new Match();
    final NameColors names = new NameColors();
    final Storage storage;
    final Tracker tracker = new Tracker(this);
    final Panel panel = new Panel(this);
    public static final UUID MATCH_BAR = UUID.fromString("077ad2fc-5ea4-421b-8d21-6072a39c445d");
    private final ServerBossEvent bar = new ServerBossEvent(MATCH_BAR, Component.empty(),
        BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.PROGRESS);
    private final Map<UUID,ServerPlayer> online = new HashMap<>();
    private final Map<UUID,Level> dimensions = new HashMap<>();
    private final Set<UUID> respawn = new HashSet<>();
    private final Set<UUID> pendingSpectators = new HashSet<>();
    private final Set<UUID> concealed = new HashSet<>();
    final CrouchTimer crouch = new CrouchTimer();
    boolean hidden(ServerPlayer p) { return Visibility.hidden(p, crouch.revealed(p.getUUID())); }
    private long tick;
    private final RestartTimer restart = new RestartTimer();
    private String result = "";

    private Game(MinecraftServer server) {
        this.server = server;
        storage = new Storage(server, match);
    }
    public static boolean admin(ServerPlayer p) {
        return p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
    List<ServerPlayer> players() { return server.getPlayerList().getPlayers(); }
    int present(Match.Team team) {
        return (int)players().stream().filter(p -> match.selected(p.getUUID()) && match.team(p.getUUID()) == team).count();
    }
    String readiness() {
        int total = 0, ready = 0;
        StringJoiner waiting = new StringJoiner("、");
        for (var player : players()) {
            UUID id = player.getUUID();
            if (match.team(id) == WATCH) continue;
            total++;
            if (match.ready(id)) ready++;
            else waiting.add(player.getPlainTextName());
        }
        return "已准备 " + ready + "/" + total + "\n" + waiting;
    }
    void ready(ServerPlayer player, boolean value) {
        if (restart.pending() || match.running()) throw new IllegalStateException("当前不能准备");
        if (value) match.prepare(player.getUUID());
        else {
            match.unprepare(player.getUUID());
            if (match.countingDown()) cancelCountdown(player.getPlainTextName() + " 取消了准备");
        }
        names.sync(this);
    }
    public static void leave(ServerPlayer player) {
        Game game = GAMES.get(player.level().getServer());
        if (game == null) return;
        var id = player.getUUID();
        game.match.unprepare(id);
        game.crouch.forget(id);
        if (game.match.countingDown() && game.match.team(id) != WATCH)
            game.cancelCountdown(player.getPlainTextName() + " 已离线");
    }
    public ChatType.Bound teamMessage(ServerPlayer sender,ServerPlayer recipient,ChatType.Bound original) {
        if (!match.rules().teamChat()) return original;
        if (server.getPlayerList().getPlayer(sender.getUUID()) != sender) return null;
        var team=match.channel(sender.getUUID());
        if (team==null) return original;
        if (!match.receivesChat(sender.getUUID(),recipient.getUUID())) return null;
        var label=Component.literal(team.title).withColor(team==HUNTER?0xff5555:team==RUNNER?0x579cff:0xffffff);
        return ChatType.bind(ChatType.TEAM_MSG_COMMAND_INCOMING,sender).withTargetName(label);
    }
    public static void broadcastAll(ServerPlayer sender,PlayerChatMessage message) {
        var players=sender.level().getServer().getPlayerList();
        if(players.getPlayer(sender.getUUID())!=sender)return;
        var label=Component.literal("全体 · ").withColor(0xffce67).append(sender.getDisplayName());
        players.broadcastChatMessage(message,sender,ChatType.bind(ChatType.SAY_COMMAND,sender.registryAccess(),label));
    }
    void syncVoice() {
        var bridge=TeamVoice.active;
        if(bridge==null)return;
        Map<UUID,Match.Team> next=new HashMap<>();
        if(match.rules().teamVoice())for(var player:players()){
            UUID id=player.getUUID();
            var channel=match.channel(id);
            if(channel!=null)next.put(id,channel);
        }
        bridge.sync(next);
    }
    void channelNotice(ServerPlayer player) {
        var team=match.channel(player.getUUID());
        boolean local=team!=null && match.rules().teamChat();
        String label=local ? team.title+"频道  ·  /g <消息> 发给全服" : "文字频道  ·  全服";
        player.sendSystemMessage(Component.literal(label).withColor(0x79dfd2));
        var bridge=TeamVoice.active;
        if(team!=null && match.rules().teamVoice() && bridge!=null && !bridge.groupsEnabled())
            player.sendSystemMessage(Component.literal("语音服已禁用分组，队内语音暂停").withColor(0xffad68));
    }
    private void say(String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(Brand.NAME + "  ·  " + text).withColor(0x73F1D2), false);
    }
    boolean restartPending() { return restart.pending(); }
    void cancelRestart() {
        if (!restart.pending()) return;
        restart.cancel();
        say("已取消本次重启，保留当前地图");
    }
    private String restartNotice() {
        return "可留在服内自由活动。全员退出并连续空服 " + match.rules().restartSeconds()
            + " 秒后" + (storage.keepWorld() ? "重启，保留当前地图" : storage.resetWorld() ? "停服备份并更换种子" : "重启并更换比赛地图") + "。有人回来会重新计时。";
    }
    String status() {
        if (restart.pending()) return result + "  ·  等待全员退出";
        return match.running() ? "比赛中   " + time() : result.isEmpty() ? "等待开局" : result;
    }
    String time() { return "%02d:%02d".formatted(match.seconds()/60, match.seconds()%60); }
    public void show(ServerPlayer p, boolean hud) { panel.home(p, hud, ""); }
    public void click(ServerPlayer p, String action, net.minecraft.nbt.CompoundTag data) {
        if (server.getPlayerList().getPlayer(p.getUUID()) == p) panel.click(p, action, data);
    }
    public boolean use(ServerPlayer p, net.minecraft.world.item.ItemStack item) {
        if (!match.running() || !Tracker.compass(item) || !match.rules().canTrack(match.team(p.getUUID()))) return false;
        panel.targets(p, panel.prefersHud(p), 0);
        return true;
    }
    private void applyMode(ServerPlayer p) {
        var mode = match.team(p.getUUID()) == WATCH ? GameType.SPECTATOR : GameType.SURVIVAL;
        if (mode != p.gameMode()) p.setGameMode(mode);
    }
    private void give(ServerPlayer p, boolean initial) {
        var team = match.team(p.getUUID());
        if (team == WATCH) return;
        if (match.rules().canTrack(team)) Tracker.ensure(p);
        if (initial || match.rules().gearOnRespawn()) (team == HUNTER ? storage.hunters : storage.runners).give(p);
    }
    private Set<UUID> checkPlayers() {
        if (restart.pending()) throw new IllegalStateException("本局已结束，正在等待全员退出后重启");
        for (var p : players()) {
            if (!p.isAlive()) throw new IllegalStateException("请等待玩家重生后开始");
            var team = match.team(p.getUUID());
            if (match.rules().canTrack(team) && p.getInventory().getFreeSlot() < 0 && !p.getInventory().contains(Tracker::compass))
                throw new IllegalStateException(p.getPlainTextName() + " 需要腾出一个背包格");
        }
        return players().stream().map(ServerPlayer::getUUID).collect(Collectors.toSet());
    }
    void beginCountdown(boolean force) {
        match.beginCountdown(checkPlayers(), force);
        panel.dismiss();
        say((force ? "管理员已选择强制开始" : "全员已准备") + "，5 秒后正式开局");
    }
    void cancelCountdown(String reason) {
        match.cancelCountdown();
        panel.dismiss();
        for (var p : players()) p.connection.send(new ClientboundClearTitlesPacket(true));
        say(reason + "，倒计时已取消，请管理员重新开始");
    }
    private void countdownTick() {
        int number = match.countdownTick();
        if (number < 0) return;
        if (number == 0) {
            try { start(); }
            catch (IllegalStateException e) { cancelCountdown(e.getMessage()); return; }
        }
        boolean go = number == 0;
        for (var p : players()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(0, go ? 26 : 16, go ? 10 : 4));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(go
                ? match.goal().title : "即将开局").withColor(0xFFFFFF)));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(go ? "开始！" : "" + number)
                .withColor(go ? 0x73F1D2 : 0xFFDA76)));
            p.connection.send(new ClientboundSoundPacket(go ? SoundEvents.NOTE_BLOCK_PLING : SoundEvents.NOTE_BLOCK_HAT,
                SoundSource.PLAYERS, p.getX(), p.getY(), p.getZ(), 0.9f, go ? 1.5f : 1.0f, tick));
        }
    }
    // The replay bridge hooks this method. Call it only when the clock reaches zero.
    void start() {
        match.start(checkPlayers());
        for (var p : players()) storage.modes.putIfAbsent(p.getUUID(), p.gameMode());
        try { storage.saveModes(); }
        catch (IllegalStateException e) { match.finish(); throw e; }
        syncVoice();
        panel.dismiss();
        dimensions.clear();
        respawn.clear();
        pendingSpectators.clear();
        for (var p : players()) {
            dimensions.put(p.getUUID(), p.level());
            applyMode(p);
            give(p, true);
            bar.addPlayer(p);
        }
        updateBar();
        say("开局！逃生者目标 · " + match.goal().title + "   未选队的玩家将观战");
    }
    private void restore(ServerPlayer p) {
        GameType previous = storage.modes.remove(p.getUUID());
        if (previous != null) {
            if (p.gameMode() != previous) p.setGameMode(previous);
            Tracker.clean(p);
        }
    }
    void finish(Match.Result outcome) {
        if (!match.running() || outcome == null) return;
        result = switch (outcome) {
            case RUNNERS -> "逃生者获胜";
            case HUNTERS -> "猎人获胜";
            case CANCELLED -> "管理员已结束比赛";
        };
        result += "   " + time();
        crouch.clear();
        match.finish();
        names.sync(this);
        syncVoice();
        panel.invalidate();
        respawn.clear();
        pendingSpectators.clear();
        dimensions.clear();
        tracker.clear();
        bar.removeAllPlayers();
        for (var p : players()) restore(p);
        try { storage.saveModes(); }
        catch (IllegalStateException e) { say(e.getMessage()); }
        say(result);
        restart.afterMatch(outcome, storage.automatic());
        if (restart.pending()) say(restartNotice());
    }
    public void death(ServerPlayer p) {
        UUID id = p.getUUID();
        if (!match.running() || match.team(id) == WATCH) return;
        panel.closeTeammates(p);
        crouch.forget(id);
        var end = match.death(id);
        if (match.eliminated(id)) {
            respawn.remove(id);
            if (end == null) {
                pendingSpectators.add(id);
                syncVoice();
                names.sync(this);
            }
            say(p.getPlainTextName() + " 已出局");
        } else respawn.add(id);
        finish(end);
    }
    public void portal(ServerPlayer p) {
        if (match.running()) travel(p, true);
    }
    private void travel(ServerPlayer p, boolean portal) {
        dimensions.put(p.getUUID(), p.level());
        var dim = p.level().dimension();
        int before = match.reached();
        var outcome = match.travel(p.getUUID(), portal, dim == Level.NETHER, dim == Level.END);
        if (match.reached() > before) say(p.getPlainTextName() + " 已达标  " + match.reached() + "/" + match.threshold());
        finish(outcome);
    }
    public void dragon(Level level) {
        if (!match.running() || level.dimension() != Level.END) return;
        finish(match.dragon(players().stream().filter(p -> p.level() == level && p.isAlive() && match.team(p.getUUID()) == RUNNER).count()));
    }
    private void updateBar() {
        var rules = match.rules();
        long progress = match.goal() == Match.Goal.DRAGON ? players().stream().filter(p -> p.isAlive()
            && p.level().dimension()==Level.END && match.team(p.getUUID())==RUNNER).count() : match.reached();
        String count = " " + progress + "/" + match.threshold();
        String limit = rules.minutes() == 0 ? "" : "/" + rules.minutes() + "分";
        bar.setName(Component.literal(time() + limit + "   " + match.goal().title + count + "   猎 " +
            match.count(HUNTER) + " · 逃 " + match.count(RUNNER)));
        bar.setProgress(match.progress());
    }
    private void joined(ServerPlayer p, ServerPlayer old) {
        var id = p.getUUID();
        if (old != null) bar.removePlayer(old);
        if ((old==null || old.connection!=p.connection) && match.channel(id)!=null) channelNotice(p);
        if (!match.running()) {
            if (storage.modes.containsKey(id)) { restore(p); storage.saveModes(); }
            if (restart.pending() && (old == null || old.connection != p.connection))
                p.sendSystemMessage(Component.literal(result + "  ·  " + restartNotice()).withColor(0x73F1D2));
            return;
        }
        if (storage.modes.putIfAbsent(id, p.gameMode()) == null) storage.saveModes();
        dimensions.put(id, p.level());
        applyMode(p);
        bar.addPlayer(p);
        if (respawn.remove(id)) give(p, false);
    }
    public void tickRestart() {
        if (!restart.pending() || !server.isRunning()) return;
        // The live list also includes spectators, operators and players who joined after the win.
        if (!restart.tick(players().isEmpty(), match.rules().restartSeconds())) return;
        if (storage.requestRestart(server.overworld().getSeed())) server.halt(false);
        else say("未能确认重启请求，已取消本次重启");
    }
    public void tick() {
        tick++;
        // Complete vanilla death processing first. The respawn replaces the player in the
        // online list, so it must happen before iterating it. joined() applies spectator mode.
        if (!pendingSpectators.isEmpty()) {
            var pending = Set.copyOf(pendingSpectators);
            pendingSpectators.clear();
            for (UUID id : pending) {
                var dead = server.getPlayerList().getPlayer(id);
                if (dead == null || !match.running() || !match.eliminated(id) || !dead.isDeadOrDying()) continue;
                dead.connection.handleClientCommand(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(
                        net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
            }
        }
        // Keep the normal refresh cadence for movement. A new concealment must clear
        // every viewer's previous coordinates and lodestone lock on this same tick.
        boolean changed = concealed.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (var player : players()) {
            UUID id = player.getUUID();
            if (match.running()) changed |= crouch.sample(id, match.team(id) != WATCH && player.isAlive()
                && !player.isSpectator() && Visibility.crouching(player), tick);
            changed |= hidden(player) ? concealed.add(id) : concealed.remove(id);
        }
        if (tick % 5 == 0 || players().size() != online.size()) syncVoice();
        if (!match.running() && !match.countingDown() && tick % 10 != 0) {
            if (changed || tick % 5 == 0) names.sync(this);
            return;
        }
        online.entrySet().removeIf(e -> {
            if (server.getPlayerList().getPlayer(e.getKey()) != null) return false;
            bar.removePlayer(e.getValue());
            dimensions.remove(e.getKey());
            crouch.forget(e.getKey());
            panel.forget(e.getKey());
            return true;
        });
        for (var p : players()) {
            UUID id = p.getUUID();
            var old = online.put(id, p);
            if (old != p) {
                try { joined(p, old); }
                catch (IllegalStateException e) { say(e.getMessage()); finish(Match.Result.CANCELLED); }
            }
            if (!match.running() || !p.isAlive()) continue;
            if (dimensions.get(id) != p.level()) travel(p, false);
            if (match.running() && (changed || tick % 10 == 0) && match.team(id) == WATCH && !p.isSpectator())
                applyMode(p);
        }
        // Resolve respawns and dimension changes before sampling. A lock click can also request an early frame.
        boolean items = match.running() && (changed || tick % 10 == 0 || tracker.needsRefresh());
        if (items || changed || tick % 5 == 0) names.sync(this);
        if (items) tracker.refresh(names.feed);
        if (match.running()) {
            finish(match.advance(online.keySet()));
            if (match.running() && tick % 20 == 0) updateBar();
        } else if (match.countingDown()) countdownTick();
    }
}
