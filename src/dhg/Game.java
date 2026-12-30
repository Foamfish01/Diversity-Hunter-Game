package dhg;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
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
    final Storage storage;
    final Tracker tracker = new Tracker(this);
    final Panel panel = new Panel(this);
    private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(),
        BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.PROGRESS);
    private final Map<UUID,ServerPlayer> online = new HashMap<>();
    private final Map<UUID,Level> dimensions = new HashMap<>();
    private final Set<UUID> respawn = new HashSet<>();
    private long tick;
    private int restart = -1;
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
    private void say(String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal("猎人游戏  ·  " + text).withColor(0x73F1D2), false);
    }
    String status() {
        if (restart >= 0) return "换图重启中  " + (restart/20+1) + " 秒";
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
    void start() {
        if (restart >= 0) throw new IllegalStateException("服务器即将重启");
        for (var p : players()) {
            if (!p.isAlive()) throw new IllegalStateException("请等待玩家重生后开始");
            var team = match.team(p.getUUID());
            if (match.rules().canTrack(team) && p.getInventory().getFreeSlot() < 0 && !p.getInventory().contains(Tracker::compass))
                throw new IllegalStateException(p.getPlainTextName() + " 需要腾出一个背包格");
        }
        match.start(players().stream().map(ServerPlayer::getUUID).collect(Collectors.toSet()));
        for (var p : players()) storage.modes.putIfAbsent(p.getUUID(), p.gameMode());
        try { storage.saveModes(); }
        catch (IllegalStateException e) { match.finish(); throw e; }
        panel.invalidate();
        dimensions.clear();
        respawn.clear();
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
        match.finish();
        panel.invalidate();
        respawn.clear();
        dimensions.clear();
        tracker.clear();
        bar.removeAllPlayers();
        for (var p : players()) restore(p);
        try { storage.saveModes(); }
        catch (IllegalStateException e) { say(e.getMessage()); }
        say(result);
        if (outcome != Match.Result.CANCELLED && storage.rotate && storage.managed()) {
            restart = match.rules().restartSeconds() * 20;
            say(match.rules().restartSeconds() + " 秒后将重启并重新生成比赛地图");
        }
    }
    public void death(ServerPlayer p) {
        UUID id = p.getUUID();
        if (!match.running() || match.team(id) == WATCH) return;
        var end = match.death(id);
        if (match.team(id) == WATCH) say(p.getPlainTextName() + " 已出局");
        else respawn.add(id);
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
        if (match.reached() > before) say(p.getPlainTextName() + " 已达标  " + match.reached() + "/" + match.rules().required());
        finish(outcome);
    }
    public void dragon(Level level) {
        if (!match.running() || level.dimension() != Level.END) return;
        finish(match.dragon(players().stream().anyMatch(p -> p.level() == level && p.isAlive() && match.team(p.getUUID()) == RUNNER)));
    }
    private void updateBar() {
        var rules = match.rules();
        String count = match.goal() == Match.Goal.DRAGON ? "" : " " + match.reached() + "/" + rules.required();
        String limit = rules.minutes() == 0 ? "" : "/" + rules.minutes() + "分";
        bar.setName(Component.literal(time() + limit + "   " + match.goal().title + count + "   猎 " +
            match.count(HUNTER) + " · 逃 " + match.count(RUNNER)));
        bar.setProgress(match.progress());
    }
    private void joined(ServerPlayer p, ServerPlayer old) {
        var id = p.getUUID();
        if (old != null) bar.removePlayer(old);
        if (!match.running()) {
            if (storage.modes.containsKey(id)) { restore(p); storage.saveModes(); }
            p.sendSystemMessage(Component.literal("猎人游戏   /dhg 打开对话框   ·   安装客户端模组后按 H 打开 HUD").withColor(0x76E7CF));
            return;
        }
        if (storage.modes.putIfAbsent(id, p.gameMode()) == null) storage.saveModes();
        dimensions.put(id, p.level());
        applyMode(p);
        bar.addPlayer(p);
        if (respawn.remove(id)) give(p, false);
    }
    public void tick() {
        tick++;
        if (restart > 0 && restart % 20 == 0 && restart <= 100) say((restart / 20) + " 秒后换图");
        if (restart > 0 && --restart == 0) {
            if (storage.requestRestart()) server.halt(false);
            else { restart = -1; say("未确认比赛地图归属，已取消换图"); }
        }
        if (!match.running() && tick % 10 != 0) return;
        online.entrySet().removeIf(e -> {
            if (server.getPlayerList().getPlayer(e.getKey()) != null) return false;
            bar.removePlayer(e.getValue());
            dimensions.remove(e.getKey());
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
            if (match.running() && tick % 10 == 0) {
                if (match.team(id) == WATCH && !p.isSpectator()) applyMode(p);
                tracker.update(p);
            }
        }
        if (match.running()) {
            finish(match.advance(online.keySet()));
            if (match.running() && tick % 20 == 0) updateBar();
        }
    }
}
