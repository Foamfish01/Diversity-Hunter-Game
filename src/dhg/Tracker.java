package dhg;

import java.util.*;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import static dhg.Match.Team.*;

final class Tracker {
    private static final String MARK = "dhg_tracker";
    private final Map<UUID,UUID> locks = new HashMap<>();
    private final Game game;
    private boolean requested;
    Tracker(Game game) { this.game = game; }

    static boolean compass(ItemStack stack) {
        if (stack.getItem() != Items.COMPASS) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(MARK);
    }
    static void ensure(ServerPlayer p) {
        if (!p.getInventory().contains(Tracker::compass)) give(p, null);
    }
    private static void give(ServerPlayer p, LodestoneTracker tracker) {
        var bag = p.getInventory();
        if (bag.getFreeSlot() < 0) return;
        var stack = new ItemStack(Items.COMPASS);
        var data = new CompoundTag();
        data.putBoolean(MARK, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("追踪指南针 · 右键选择目标").withColor(0x63E6CB));
        if (tracker != null) stack.set(DataComponents.LODESTONE_TRACKER, tracker);
        bag.add(stack);
    }
    static void clean(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++)
            if (compass(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
    }
    void clear() { locks.clear(); requested = false; }
    boolean needsRefresh() { return requested; }
    private ServerPlayer opponent(ServerPlayer p, UUID id) {
        if (id == null) return null;
        var q = game.server.getPlayerList().getPlayer(id);
        if (q == null || q.level() != p.level() || Visibility.hidden(q)) return null;
        var other = game.match.team(p.getUUID()) == HUNTER ? RUNNER : HUNTER;
        return game.match.team(id) == other ? q : null;
    }
    List<ServerPlayer> targets(ServerPlayer p) {
        var team = game.match.team(p.getUUID());
        if (!game.match.running() || !game.match.rules().canTrack(team)) return List.of();
        var other = team == HUNTER ? RUNNER : HUNTER;
        // Only opening the paginated menu needs an ordered list.
        return game.players().stream().filter(q -> q.level() == p.level() && game.match.team(q.getUUID()) == other
            && !Visibility.hidden(q)).sorted(Comparator.comparingDouble(q -> p.distanceToSqr(q))).toList();
    }
    void lock(ServerPlayer p, String id) {
        if (id.equals("auto")) locks.remove(p.getUUID());
        else {
            UUID uuid = UUID.fromString(id);
            if (!game.match.running() || !game.match.rules().canTrack(game.match.team(p.getUUID())) || opponent(p, uuid) == null)
                throw new IllegalArgumentException("该目标已离开当前维度或退出比赛");
            locks.put(p.getUUID(), uuid);
        }
        // Coalesce clicks and consume a fresh frame at the end of this server tick.
        requested = true;
    }
    void refresh(BearingFeed feed) {
        requested = false;
        for (var p : game.players()) {
            if (game.match.rules().canTrack(game.match.team(p.getUUID())) && p.isAlive())
                update(p, feed.sight(p));
        }
    }
    private void update(ServerPlayer p, TrackingFrame.Sight sight) {
        var target = opponent(p, locks.get(p.getUUID()));
        boolean fixed = target != null;
        if (!fixed) target = opponent(p, sight.nearest());
        var point = target == null ? Optional.<GlobalPos>empty() :
            Optional.of(GlobalPos.of(target.level().dimension(), target.blockPosition()));
        var tracker = new LodestoneTracker(point, false);
        var inv = p.getInventory();
        boolean found = false;
        for (int i=0; i<inv.getContainerSize(); i++) {
            var stack = inv.getItem(i);
            if (!compass(stack)) continue;
            found = true;
            if (!tracker.equals(stack.get(DataComponents.LODESTONE_TRACKER)))
                stack.set(DataComponents.LODESTONE_TRACKER, tracker);
        }
        if (!found) give(p, tracker);
        if (!compass(p.getMainHandItem()) && !compass(p.getOffhandItem())) return;
        String status = target == null ? "当前维度没有可追踪的对手" :
            (fixed ? "锁定  " : "最近  ") + target.getPlainTextName() + "   ·   " + Math.round(p.distanceTo(target))
            + " 格   ·   " + game.match.rules().radius() + " 格内 " + sight.nearby() + " 人";
        p.sendSystemMessage(Component.literal(status).withColor(0x73F1D2), true);
    }
}
