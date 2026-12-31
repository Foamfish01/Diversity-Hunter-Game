package dhg;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

/** Pin buttons to server-selected UUIDs. Never keep a live inventory or accept a client slot/target. */
record Teammates(List<Member> members, int index, int last, UUID selected) {
    record Member(UUID id, String name) {}
    private static final int ROWS = 5;
    private static final List<EquipmentSlot> EQUIPMENT = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
        EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND);

    static boolean allowed(Game game, ServerPlayer viewer) {
        return game.match.canViewTeammates(viewer.getUUID()) && viewer.isAlive() && !viewer.isSpectator();
    }
    private static boolean visible(Game game, ServerPlayer viewer, ServerPlayer target) {
        return target != null && game.match.canViewInventory(viewer.getUUID(),target.getUUID())
            && target.isAlive() && !target.isSpectator();
    }
    static Teammates open(Game game, ServerPlayer viewer, int page, UUID pick) {
        var all = game.players().stream().filter(p -> visible(game,viewer,p))
            .map(p -> new Member(p.getUUID(),p.getPlainTextName()))
            .sorted(Comparator.comparing(Member::name,String.CASE_INSENSITIVE_ORDER)).toList();
        int last = Math.max(0,(all.size()-1)/ROWS);
        int index = Math.clamp(page,0,last);
        for (int i=0;i<all.size();i++) if (all.get(i).id().equals(pick)) index=i/ROWS;
        var members = List.copyOf(all.subList(index*ROWS,Math.min(all.size(),(index+1)*ROWS)));
        UUID selected = members.stream().map(Member::id).filter(id -> id.equals(pick)).findFirst()
            .orElse(members.isEmpty()?null:members.getFirst().id());
        return new Teammates(members,index,last,selected);
    }

    // Only visual properties cross the wire. Omit book pages, container contents, map IDs,
    // compass locations, custom NBT and arbitrary text events.
    private static ItemStack icon(ItemStack source) {
        ItemStack item = new ItemStack(source.getItem(),source.getCount());
        if (source.isDamaged() && item.isDamageableItem()) item.setDamageValue(source.getDamageValue());
        item.copyFrom(DataComponents.ENCHANTMENTS,source);
        if (source.has(DataComponents.CUSTOM_NAME))
            item.set(DataComponents.CUSTOM_NAME,Component.literal(source.getHoverName().getString(64)));
        return item;
    }
    private static String amount(float value) {
        return value==(int)value ? Integer.toString((int)value) : String.format(Locale.ROOT,"%.1f",value);
    }
    private static String duration(int ticks) {
        int seconds=Math.ceilDiv(ticks,20);
        return String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
    }
    void snapshot(Game game, ServerPlayer viewer, boolean hud, Consumer<Component> line) {
        if (!allowed(game,viewer)) return;
        ServerPlayer target = null;
        int current = -1;
        List<Component> health = new ArrayList<>();
        for (int i=0;i<members.size();i++) {
            Member member=members.get(i);
            var p = game.server.getPlayerList().getPlayer(member.id());
            if (!visible(game,viewer,p)) {
                health.add(Panel.text(member.name()+"    "+(game.match.eliminated(member.id())?"已出局":"暂离"),Panel.WHITE));
                continue;
            }
            if (member.id().equals(selected)) { target=p;current=i; }
            String hp=amount(p.getHealth())+"/"+amount(p.getMaxHealth());
            if (p.getAbsorptionAmount()>0) hp+=" +"+amount(p.getAbsorptionAmount());
            health.add(Panel.text(member.name()+"    "+hp,Panel.JADE));
        }
        String pages=(index+1)+"/"+(last+1);
        if (hud) {
            // The last row carries items and active effects. Older clients ignore non-item hovers.
            int hand=target==null?-1:target.getInventory().getSelectedSlot();
            line.accept(Component.literal(current+" "+hand+" "+pages));
        } else if (members.isEmpty()) line.accept(Panel.text("暂无在线队友",Panel.WHITE));
        else if (last>0) line.accept(Panel.text(pages,Panel.WHITE));
        health.forEach(line);
        var slots=Component.empty();
        if (target!=null) {
            if (!hud) line.accept(Panel.text(target.getPlainTextName(),Panel.GOLD));
            for (var active : target.getActiveEffects()) {
                var type=active.getEffect().value();
                String id=BuiltInRegistries.MOB_EFFECT.getKey(type).toString();
                int level=active.getAmplifier()+1;
                String time=active.isInfiniteDuration()?"无限":duration(active.getDuration());
                if (hud) {
                    var hover=new HoverEvent.ShowText(Component.literal(id+" "+level+" "+time));
                    slots.append(type.getDisplayName().copy().withStyle(s->s.withHoverEvent(hover)));
                } else line.accept(type.getDisplayName().copy().append(" "+level+"    "+time));
            }
            if (!hud) line.accept(Panel.text("物品栏",Panel.GOLD));
            for (int i=0;i<36+EQUIPMENT.size();i++) {
                ItemStack source = i<36 ? target.getInventory().getItem(i) : target.getItemBySlot(EQUIPMENT.get(i-36));
                if (source.isEmpty()) continue;
                ItemStack item=icon(source);
                var hover=new HoverEvent.ShowItem(ItemStackTemplate.fromNonEmptyStack(item));
                if (hud) slots.append(Component.literal(Integer.toString(i)).withStyle(s->s.withHoverEvent(hover)));
                else {
                    String group = i<9?"快捷栏 "+(i+1):i<36?"背包 "+(i-8):i==40?"副手":"护甲";
                    line.accept(Component.literal(group+"    ").append(item.getHoverName()).append(" × "+item.getCount())
                        .withStyle(s->s.withHoverEvent(hover)));
                }
            }
        }
        if (hud) line.accept(slots);
    }
}
