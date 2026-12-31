package dhg;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.body.*;
import net.minecraft.server.dialog.input.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.ResolvableProfile;
import static dhg.Match.Team.*;

/** Both surfaces use the vanilla dialog packet. The server owns each single-use action. */
final class Panel {
    static final int JADE = 0x66E5C0, CORAL = 0xFF987B, GOLD = 0xFFD58A, WHITE = 0xE4EDF0;
    private final Game game;
    private final Map<UUID,Page> pages = new HashMap<>();
    private final Set<UUID> hudPlayers = new HashSet<>();
    private long serial;

    Panel(Game game) { this.game = game; }
    void invalidate() {
        for (var page : pages.values()) if (page.squad != null) page.clear();
        pages.clear();
    }
    void closeTeammates(ServerPlayer p) {
        var page = pages.get(p.getUUID());
        if (page != null && page.squad != null) {
            pages.remove(p.getUUID());
            page.clear();
        }
    }
    void dismiss() {
        for (var page : pages.values()) page.clear();
        pages.clear();
    }
    void forget(UUID id) { pages.remove(id); hudPlayers.remove(id); }
    boolean prefersHud(ServerPlayer p) { return hudPlayers.contains(p.getUUID()); }

    static Component text(String label, int color) { return Component.literal(label).withColor(color); }
    private record Option(boolean admin, Consumer<CompoundTag> run) {}
    private final class Page {
        final ServerPlayer p;
        final boolean hud;
        final String title;
        final List<DialogBody> body = new ArrayList<>();
        final List<ActionButton> buttons = new ArrayList<>();
        final List<Input> inputs = new ArrayList<>();
        final Map<String,Option> routes = new HashMap<>();
        final String prefix = "v" + (++serial) + "/";
        Teammates squad;
        int lastPoll;
        Page(ServerPlayer p, boolean hud, String title) { this.p = p; this.hud = hud; this.title = title; }
        void line(Component value) { body.add(new PlainMessage(value, 306)); }
        void line(String value, int color) { line(text(value, color)); }
        void input(String key, String label, String value, int max) {
            inputs.add(new Input(key, new TextInput(290, text(label, WHITE), true, value, max, Optional.empty())));
        }
        void option(String label, int color, boolean admin, Consumer<CompoundTag> action) {
            if (admin && !Game.admin(p)) return;
            String path = prefix + routes.size();
            routes.put(path, new Option(admin, action));
            var click = new CustomAll(Identifier.fromNamespaceAndPath("diversityhunter", path), Optional.empty());
            buttons.add(new ActionButton(new CommonButtonData(text(label, color), 145), Optional.of(click)));
        }
        void link(String label, int color, Runnable run) { option(label, color, false, data -> run.run()); }
        void op(String label, int color, Runnable run) { option(label, color, true, data -> run.run()); }
        void back() { link("返回大厅", WHITE, () -> home(p, hud, "")); }
        void clear() {
            p.connection.send(net.minecraft.network.protocol.common.ClientboundClearDialogPacket.INSTANCE);
        }
        MultiActionDialog build(boolean update) {
            // Older clients should show the vanilla buttons instead of hiding new lobby actions.
            boolean lobby = !game.match.running() && (title.equals(Brand.NAME) || title.equals("强制开始")
                || title.startsWith("在线名单") || title.equals("确认开局") || title.endsWith("阵营预览"));
            String marker = update ? "dhg:team_sync" : squad != null ? "dhg:team" : lobby ? "dhg:ready" : "dhg:hud";
            var common = new CommonDialogData(text(title, JADE), hud ? Optional.of(Component.literal(marker)) : Optional.empty(),
                true, false, DialogAction.CLOSE, List.copyOf(body), List.copyOf(inputs));
            return new MultiActionDialog(common, List.copyOf(buttons), Optional.empty(), 2);
        }
        void open() {
            pages.put(p.getUUID(), this);
            if (hud) hudPlayers.add(p.getUUID()); else hudPlayers.remove(p.getUUID());
            p.openDialog(Holder.direct(build(false)));
        }
        void poll() {
            if (!Teammates.allowed(game,p)) { closeTeammates(p); return; }
            int now = game.server.getTickCount();
            if (now - lastPoll < 10) return;
            lastPoll = now;
            body.clear();
            squad.snapshot(game,p,true,this::line);
            p.openDialog(Holder.direct(build(true)));
        }
    }
    void click(ServerPlayer p, String path, CompoundTag data) {
        Page page = pages.get(p.getUUID());
        if (page == null || page.p != p) return;
        // Polls can only read the current server-selected page. They never consume a click.
        if (page.hud && page.squad != null && path.equals(page.prefix+"sync")) {
            page.poll();
            return;
        }
        if (!page.routes.containsKey(path)) return;
        pages.remove(p.getUUID());
        var option = page.routes.get(path);
        if (option.admin && !Game.admin(p)) { home(p, page.hud, "需要管理员权限"); return; }
        try { option.run.accept(data); }
        catch (IllegalArgumentException | IllegalStateException e) { home(p, page.hud, e.getMessage()); }
    }

    void home(ServerPlayer p, boolean hud, String notice) {
        if (game.match.countingDown()) {
            var countdown = new Page(p, false, "开局倒计时");
            countdown.line("取消准备将中止倒计时", GOLD);
            if (game.match.ready(p.getUUID()))
                countdown.link("取消准备", WHITE, () -> game.ready(p, false));
            countdown.op("取消倒计时", CORAL, () -> game.cancelCountdown("管理员取消了开局"));
            countdown.link("返回游戏", WHITE, () -> {});
            countdown.open();
            return;
        }
        Page ui = new Page(p, hud, Brand.NAME);
        var m = game.match;
        var id = p.getUUID();
        var t = m.team(id);
        var name = m.selected(id) || m.running() ? t.title : "未选队";
        String lives = m.running() && t != WATCH ? (m.lives(id) == -1 ? " · 无限生命" : " · 剩余 " + m.lives(id) + " 命") : "";
        ui.line(game.status() + "    /    " + name + lives, JADE);
        ui.line("目标   " + m.goal().title + "   ·   " + m.rules().requirement() + "达成", WHITE);
        if (!m.running() && !game.restartPending()) {
            var progress = game.readiness().split("\\n", 2);
            ui.line(progress[0], JADE);
        }
        if (notice != null && !notice.isBlank()) ui.line(notice, GOLD);
        if (!m.running()) {
            for (var team : Match.Team.values()) {
                var label = (m.selected(id) && team == t ? "✓ " : "") + team.title + "  " + game.present(team);
                ui.link(label, team == HUNTER ? CORAL : team == RUNNER ? JADE : WHITE,
                    () -> { m.toggle(id, team); game.syncVoice(); game.channelNotice(p); game.names.sync(game); home(p, hud, ""); });
            }
            ui.link("在线名单", WHITE, () -> roster(p, hud, 0));
            ui.op("胜利目标", GOLD, () -> goals(p, hud));
            ui.op("比赛规则", GOLD, () -> rules(p, hud));
            ui.op("猎人装备与效果", CORAL, () -> kit(p, hud, true, game.storage.hunters, ""));
            ui.op("逃生者装备与效果", JADE, () -> kit(p, hud, false, game.storage.runners, ""));
            ui.op("赛后换图", WHITE, () -> rotate(p, hud));
            if (!game.restartPending()) {
                ui.op("开始比赛", JADE, () -> confirm(p, hud, true, false));
                ui.op("强制开始", CORAL, () -> confirm(p, hud, true, true));
                if (t != WATCH) {
                    boolean prepare = !m.ready(id);
                    ui.link(prepare ? "准备" : "取消准备", prepare ? JADE : WHITE, () -> {
                        game.ready(p, prepare);
                        home(p, hud, "");
                    });
                }
            }
            if (!Game.admin(p)) ui.link("查看规则", GOLD, () -> rules(p, hud));
            // Existing HUD clients route by label. Only the vanilla dialog shows it directly.
            if (t != WATCH) ui.link(hud ? "本队装备与队友" : "预览", WHITE, () -> preview(p, hud, 0, 0));
        } else {
            if (m.rules().canTrack(t)) ui.link("追踪对手", JADE, () -> targets(p, hud, 0));
            ui.link("比赛名单", WHITE, () -> roster(p, hud, 0));
            ui.link("本局规则", WHITE, () -> rules(p, hud));
            ui.op("结束比赛", CORAL, () -> confirm(p, hud, false, false));
            if (Teammates.allowed(game,p)) ui.link("队友", JADE, () -> teammates(p,hud,0,null));
        }
        ui.open();
    }
    private void teammates(ServerPlayer p, boolean hud, int page, UUID selected) {
        if (!Teammates.allowed(game,p)) { home(p,hud,""); return; }
        var view = Teammates.open(game,p,page,selected);
        var ui = new Page(p,hud,"队友");
        ui.squad = view;
        ui.lastPoll = game.server.getTickCount();
        view.snapshot(game,p,hud,ui::line);
        for (var member : view.members())
            ui.link(member.name(), WHITE, () -> teammates(p,hud,view.index(),member.id()));
        if (view.index()>0) ui.link("上一页",WHITE,()->teammates(p,hud,view.index()-1,null));
        if (view.index()<view.last()) ui.link("下一页",WHITE,()->teammates(p,hud,view.index()+1,null));
        ui.link("刷新",WHITE,()->teammates(p,hud,view.index(),view.selected()));
        ui.link("返回比赛",WHITE,()->home(p,hud,""));
        ui.open();
    }
    private static Component previewRow(Component label, String detail, Identifier id, int color) {
        return label.copy().append("    " + detail).withColor(color).withStyle(style ->
            style.withHoverEvent(new HoverEvent.ShowText(Component.literal(id.toString()))));
    }
    private void preview(ServerPlayer p, boolean hud, int gearPage, int memberPage) {
        // Resolve the requesting player's own team again on every page. Never accept a kit or team from the client.
        var team = game.match.team(p.getUUID());
        if (team == WATCH || game.match.running() || game.match.countingDown())
            throw new IllegalStateException("请在大厅选择参赛阵营");
        var kit = team == HUNTER ? game.storage.hunters : game.storage.runners;
        var items = kit.stacks();
        var effects = kit.buffs();
        var rows = new ArrayList<Component>();
        for (var stack : items)
            rows.add(previewRow(stack.getHoverName(), "× " + stack.getCount(),
                BuiltInRegistries.ITEM.getKey(stack.getItem()), WHITE));
        for (var effect : effects) {
            var type = effect.getEffect().value();
            rows.add(previewRow(type.getDisplayName(), (effect.getAmplifier()+1) + " 级 · " + (effect.getDuration()/20) + " 秒",
                BuiltInRegistries.MOB_EFFECT.getKey(type), JADE));
        }
        var members = game.players().stream().filter(q -> game.match.team(q.getUUID()) == team)
            .sorted(Comparator.comparing((ServerPlayer q) -> q != p).thenComparing(ServerPlayer::getPlainTextName)).toList();
        int gearLast = Math.max(0, (rows.size()-1)/5), memberLast = Math.max(0, (members.size()-1)/5);
        int g = Math.clamp(gearPage, 0, gearLast), m = Math.clamp(memberPage, 0, memberLast);
        var ui = new Page(p, hud, team.title + " · 阵营预览");
        ui.line("物品 " + items.size() + " · 效果 " + effects.size() + (gearLast > 0 ? "    " + (g+1) + "/" + (gearLast+1) : ""), JADE);
        for (var row : rows.subList(g*5, Math.min(g*5+5, rows.size()))) ui.line(row);
        if (rows.isEmpty()) ui.line("无初始物品或效果", WHITE);
        ui.line("本队在线 " + members.size() + " 人" + (memberLast > 0 ? "    " + (m+1) + "/" + (memberLast+1) : ""), JADE);
        for (var q : members.subList(m*5, Math.min(m*5+5, members.size()))) {
            var face = new PlayerSprite(ResolvableProfile.createUnresolved(q.getUUID()), true);
            ui.line(Component.object(face, Component.empty()).append("  " + q.getPlainTextName()));
        }
        if (g > 0) ui.link("上一页装备", WHITE, () -> preview(p, hud, g-1, m));
        if (g < gearLast) ui.link("下一页装备", WHITE, () -> preview(p, hud, g+1, m));
        if (m > 0) ui.link("上一页队友", WHITE, () -> preview(p, hud, g, m-1));
        if (m < memberLast) ui.link("下一页队友", WHITE, () -> preview(p, hud, g, m+1));
        ui.back();
        ui.open();
    }
    private void roster(ServerPlayer p, boolean hud, int page) {
        var m = game.match;
        boolean lobby = !m.running() && !game.restartPending();
        var all = new ArrayList<>(game.players());
        if (lobby) all.sort(Comparator.comparingInt(q ->
            m.team(q.getUUID()) == WATCH ? 2 : m.ready(q.getUUID()) ? 1 : 0));
        int last = Math.max(0, (all.size()-1)/8);
        page = Math.min(page, last);
        int index = page;
        var ui = new Page(p, hud, "在线名单  " + (page+1) + " / " + (last+1));
        for (var q : all.subList(page*8, Math.min(page*8+8, all.size()))) {
            var t = m.team(q.getUUID());
            String role = m.running() || m.selected(q.getUUID()) ? t.title : "未选队";
            String state = lobby && t != WATCH ? (m.ready(q.getUUID()) ? "    已准备" : "    未准备") : "";
            ui.line(role + "    " + q.getPlainTextName() + state, t == HUNTER ? 0xFF5555 : t == RUNNER ? 0x5585FF : WHITE);
        }
        if (page > 0) ui.link("上一页", WHITE, () -> roster(p, hud, index-1));
        if (page < last) ui.link("下一页", WHITE, () -> roster(p, hud, index+1));
        ui.back();
        ui.open();
    }
    private void confirm(ServerPlayer p, boolean hud, boolean start, boolean force) {
        var ui = new Page(p, hud, force ? "强制开始" : start ? "确认开局" : "结束比赛");
        if (start) {
            var progress = game.readiness().split("\\n", 2);
            if (!force && !progress[1].isEmpty()) {
                home(p, hud, "有人未准备");
                return;
            }
            ui.line("猎人 " + game.present(HUNTER) + "   /   逃生者 " + game.present(RUNNER) + "   /   " + game.match.goal().title + " · " + game.match.rules().requirement(), JADE);
            ui.line(progress[0] + (force ? "   跳过准备检查 · 倒计时 5 秒" : "   倒计时 5 秒"), force ? CORAL : WHITE);
            if (game.storage.resetWorld()) ui.line("决出胜负并全员退出后，备份世界并更换种子。", WHITE);
            else if (game.storage.keepWorld()) ui.line("决出胜负并全员退出后重启，保留地图。", WHITE);
            else if (game.storage.rotate && game.storage.managed()) ui.line("决出胜负并全员退出后重启，永久删除本局地图。", CORAL);
        } else ui.line("不判胜负，保留地图。", GOLD);
        ui.back();
        ui.op(force ? "确认强制开始" : start ? "确认开始" : "确认结束", start && !force ? JADE : CORAL, () -> {
            if (start) game.beginCountdown(force); else game.finish(Match.Result.CANCELLED);
        });
        ui.open();
    }
    private void save(ServerPlayer p, boolean hud, Match.Goal goal, Kit h, Kit r, boolean rotate, Rules rules) {
        game.storage.configure(game.match, goal, h, r, rotate, rules);
        if (!game.storage.automatic()) game.cancelRestart();
        home(p, hud, "");
    }
    private void goals(ServerPlayer p, boolean hud) {
        goals(p,hud,game.match.goal(),game.match.rules().quota(),"");
    }
    private void goals(ServerPlayer p,boolean hud,Match.Goal selected,String draft,String error) {
        var ui=new Page(p,hud,"胜利目标");
        if(!hud && selected==Match.Goal.DRAGON)ui.line("击杀时在末地存活的逃生者",WHITE);
        if(!error.isBlank())ui.line(error,CORAL);
        ui.input("quota","逃生者达标人数或百分比",draft,5);
        for(var goal:Match.Goal.values()){
            ui.option((selected==goal?"✓ ":"")+goal.title,selected==goal?JADE:WHITE,true,
                data->goals(p,hud,goal,data.getStringOr("quota",draft),""));
        }
        ui.back();
        ui.option("保存目标",JADE,true,data->{
            var s=game.storage;
            String input=data.getStringOr("quota",draft);
            Match.Goal goal=selected;
            if(hud && data.contains("goal")){
                int index=num(data,"goal");
                if(index<0 || index>=Match.Goal.values().length)throw new IllegalArgumentException("目标无效");
                goal=Match.Goal.values()[index];
            }
            try {save(p,hud,goal,s.hunters,s.runners,s.rotate,game.match.rules().withQuota(input));}
            catch(IllegalArgumentException e){goals(p,hud,goal,draft,e.getMessage());}
        });
        ui.open();
    }
    private void rules(ServerPlayer p, boolean hud) {
        var r = game.match.rules();
        var ui = new Page(p, hud, "比赛规则");
        ui.line("生命   猎人 " + lives(r.hunterLives()) + "    /    逃生者 " + lives(r.runnerLives()), WHITE);
        ui.line("掉线宽限 " + r.grace() + " 秒    /    " + (r.minutes() == 0 ? "不限时" : r.minutes() + " 分钟，超时猎人胜"), WHITE);
        ui.line(r.tracking().title + "    /    附近范围 " + r.radius() + " 格", JADE);
        ui.line("重生补给 " + (r.gearOnRespawn() ? "开" : "关") + "    /    " + r.requirement(), GOLD);
        ui.line("队内文字 "+(r.teamChat()?"开":"关")+"   /   队内语音 "+(r.teamVoice()?"开":"关"),WHITE);
        if (!game.match.running()) {
            ui.op("生命与重连", WHITE, () -> fields(p, hud, true));
            ui.op("时限与人数", WHITE, () -> fields(p, hud, false));
            ui.op("切换追踪阵营", JADE, () -> toggle(p, hud, true));
            ui.op("切换重生补给", GOLD, () -> toggle(p, hud, false));
            ui.op("切换队内文字", JADE, () -> channels(p,hud,true));
            ui.op("切换队内语音", JADE, () -> channels(p,hud,false));
        }
        ui.back();
        ui.open();
    }
    private static String lives(int n) { return n == 0 ? "无限" : String.valueOf(n); }
    private void channels(ServerPlayer p,boolean hud,boolean text) {
        var r=game.match.rules();
        var next=text?r.withChannels(!r.teamChat(),r.teamVoice()):r.withChannels(r.teamChat(),!r.teamVoice());
        var s=game.storage;
        s.configure(game.match,game.match.goal(),s.hunters,s.runners,s.rotate,next);
        game.syncVoice();
        for(var viewer:game.players()){
            if(text)game.channelNotice(viewer);
            else viewer.sendSystemMessage(Component.literal(next.teamVoice()?"已启用队内语音 · 需要 Simple Voice Chat":"队内语音已关闭 · 恢复常规语音").withColor(JADE));
        }
        rules(p,hud);
    }
    private void toggle(ServerPlayer p, boolean hud, boolean tracking) {
        var r = game.match.rules();
        var values = Rules.Tracking.values();
        var next = new Rules(r.hunterLives(), r.runnerLives(), r.grace(), r.required(), r.minutes(), r.radius(), r.restartSeconds(),
            tracking ? values[(r.tracking().ordinal()+1) % values.length] : r.tracking(), tracking ? r.gearOnRespawn() : !r.gearOnRespawn(),r.percent(),r.teamChat(),r.teamVoice());
        var s = game.storage;
        s.configure(game.match, game.match.goal(), s.hunters, s.runners, s.rotate, next);
        rules(p, hud);
    }
    private void fields(ServerPlayer p, boolean hud, boolean lives) {
        var r = game.match.rules();
        var ui = new Page(p, hud, lives ? "生命与重连" : "时限、人数与距离");
        if (lives) {
            ui.line("生命填 0 表示无限。掉线超时视为出局。", GOLD);
            ui.input("a", "猎人生命", "" + r.hunterLives(), 3);
            ui.input("b", "逃生者生命", "" + r.runnerLives(), 3);
            ui.input("c", "掉线宽限（秒）", "" + r.grace(), 4);
        } else {
            ui.line("时限 0 表示不限时。", GOLD);
            ui.input("a", "比赛时限（分钟）", "" + r.minutes(), 4);
            ui.input("b", r.percent()?"达标比例（%）":"达标人数", "" + r.required(), 4);
            ui.input("c", "附近提示范围（格）", "" + r.radius(), 4);
        }
        ui.link("返回规则", WHITE, () -> rules(p, hud));
        ui.option("保存规则", JADE, true, data -> {
            int a = num(data, "a"), b = num(data, "b"), c = num(data, "c");
            Rules next = new Rules(lives ? a : r.hunterLives(), lives ? b : r.runnerLives(), lives ? c : r.grace(),
                lives ? r.required() : b, lives ? r.minutes() : a, lives ? r.radius() : c, r.restartSeconds(), r.tracking(), r.gearOnRespawn(),r.percent(),r.teamChat(),r.teamVoice());
            var s = game.storage;
            save(p, hud, game.match.goal(), s.hunters, s.runners, s.rotate, next);
        });
        ui.open();
    }
    private static int num(CompoundTag tag, String key) {
        try { return Integer.parseInt(tag.getStringOr(key, "").trim()); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("请输入有效整数"); }
    }
    private static Kit form(CompoundTag data) {
        String items = data.getStringOr("items", ""), effects = data.getStringOr("effects", "");
        if (items.length() > 400 || effects.length() > 400) throw new IllegalArgumentException("每栏最多 400 字");
        return new Kit(items.trim(), effects.trim());
    }
    private void kit(ServerPlayer p, boolean hud, boolean hunters, Kit draft, String error) {
        var ui = new Page(p, hud, (hunters ? "猎人" : "逃生者") + "  /  开局配置");
        if(!hud){
            ui.line("物品*数量   例  bread*8,stone_sword*1", WHITE);
            ui.line("效果*等级*秒   例  speed*1*30,haste*2*60", WHITE);
        }
        if (!error.isBlank()) ui.line(error, CORAL);
        ui.input("items", "初始物品", draft.items(), 400);
        ui.input("effects", "状态效果", draft.effects(), 400);
        ui.option("常用物品", JADE, true, data -> choices(p, hud, hunters, form(data), false));
        ui.option("常用效果", JADE, true, data -> choices(p, hud, hunters, form(data), true));
        ui.back();
        ui.option("保存配置", JADE, true, data -> {
            var k = form(data);
            var s = game.storage;
            try { save(p, hud, game.match.goal(), hunters ? k : s.hunters, hunters ? s.runners : k, s.rotate, game.match.rules()); }
            catch (IllegalArgumentException e) { kit(p, hud, hunters, k, e.getMessage()); }
        });
        ui.open();
    }
    private void choices(ServerPlayer p, boolean hud, boolean hunters, Kit draft, boolean effect) {
        var ui = new Page(p, hud, effect ? "添加效果" : "添加物品");
        String[][] choices = effect ? new String[][] {
            {"速度 I · 30 秒","speed*1*30"}, {"急迫 I · 60 秒","haste*1*60"},
            {"跳跃 II · 60 秒","jump_boost*2*60"}, {"夜视 · 5 分钟","night_vision*1*300"},
            {"抗火 · 2 分钟","fire_resistance*1*120"}, {"生命恢复 · 15 秒","regeneration*1*15"},
            {"力量 I · 30 秒","strength*1*30"}, {"缓慢 I · 10 秒","slowness*1*10"}
        } : new String[][] {
            {"石剑","stone_sword*1"}, {"铁镐","iron_pickaxe*1"},
            {"面包 × 8","bread*8"}, {"金苹果 × 2","golden_apple*2"},
            {"弓","bow*1"}, {"箭 × 16","arrow*16"},
            {"水桶","water_bucket*1"}, {"橡木原木 × 8","oak_log*8"}
        };
        for (var option : choices) ui.op(option[0], WHITE, () -> {
            String old = effect ? draft.effects() : draft.items();
            String value = old.isBlank() ? option[1] : old + "," + option[1];
            var next = effect ? new Kit(draft.items(), value) : new Kit(value, draft.effects());
            try { next.check(); kit(p, hud, hunters, next, ""); }
            catch (IllegalArgumentException e) { kit(p, hud, hunters, draft, e.getMessage()); }
        });
        ui.op("返回编辑", WHITE, () -> kit(p, hud, hunters, draft, ""));
        ui.open();
    }
    private static Rules delay(Rules r, int value) {
        return new Rules(r.hunterLives(), r.runnerLives(), r.grace(), r.required(), r.minutes(),
            r.radius(), value, r.tracking(), r.gearOnRespawn(),r.percent(),r.teamChat(),r.teamVoice());
    }
    private void rotate(ServerPlayer p, boolean hud) {
        var s = game.storage;
        // Older HUDs hard-code the delete-world controls. Use a vanilla dialog for keep-world mode.
        var ui = new Page(p, hud && !s.keepWorld(), "赛后换图");
        if (s.keepWorld() || s.resetWorld()) {
            var r = game.match.rules();
            ui.line(s.resetWorld()?"自动换图  ·  已开启":"赛后重启  ·  保留当前地图", JADE);
            if (s.resetWorld()) ui.line("备份世界为 ZIP，使用新种子重启", WHITE);
            ui.line("全员退出后计时，有人回来会重新计时。", WHITE);
            ui.input("delay", "空服等待时间（5 至 300 秒）", "" + r.restartSeconds(), 3);
            ui.option("保存倒计时", JADE, true, data ->
                save(p, hud, game.match.goal(), s.hunters, s.runners, s.rotate, delay(r, num(data, "delay"))));
            if (game.restartPending()) ui.op("取消本次重启", GOLD, () -> {
                game.cancelRestart();
                home(p, hud, "");
            });
        } else if (!s.managed()) {
            ui.line(s.unavailable(), GOLD);
            ui.line("独立服启动命令前加 python arena.py --reset-world --", WHITE);
        } else {
            ui.line("自动换图  " + (s.rotate ? "已开启" : "已关闭"), JADE);
            var r = game.match.rules();
            ui.line("换图会永久删除比赛世界。手动结束保留地图。", CORAL);
            ui.input("delay", "空服等待时间（5 至 300 秒）", "" + r.restartSeconds(), 3);
            ui.line("决出胜负且全员退出后计时，有人回来会重新计时。", WHITE);
            boolean enable = !s.rotate;
            ui.option(enable ? "确认启用换图" : "关闭换图", enable ? CORAL : WHITE, true,
                data -> save(p, hud, game.match.goal(), s.hunters, s.runners, enable,
                    enable ? delay(r, num(data, "delay")) : r));
            if (s.rotate) ui.option("保存倒计时", JADE, true, data ->
                save(p, hud, game.match.goal(), s.hunters, s.runners, true, delay(r, num(data, "delay"))));
        }
        ui.back();
        ui.open();
    }
    void targets(ServerPlayer p, boolean hud, int wanted) {
        var list = game.tracker.targets(p);
        int last = Math.max(0,(list.size()-1)/6);
        int page = Math.min(last,wanted);
        var ui = new Page(p, hud, "追踪目标  " + (page+1) + " / " + (last+1));
        int radius = game.match.rules().radius();
        ui.line("同维度 " + list.size() + " 人    /    " + radius + " 格内 " + list.stream().filter(q -> p.distanceTo(q) <= radius).count() + " 人", JADE);
        for (var q : list.subList(page*6, Math.min(page*6+6, list.size()))) {
            int dist = Math.round(p.distanceTo(q));
            ui.link(q.getPlainTextName() + "  " + dist + "格", dist <= radius ? GOLD : WHITE,
                () -> game.tracker.lock(p, q.getUUID().toString()));
        }
        if (page > 0) ui.link("上一页", WHITE, () -> targets(p, hud, page-1));
        if (page < last) ui.link("下一页", WHITE, () -> targets(p, hud, page+1));
        ui.link("自动追踪最近", JADE, () -> game.tracker.lock(p, "auto"));
        ui.back();
        ui.open();
    }
}
