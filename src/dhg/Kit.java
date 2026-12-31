package dhg;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.*;
import net.minecraft.world.item.*;

record Kit(String items, String effects) {
    static final Kit HUNTER = new Kit("stone_sword*1,bread*8", "");
    static final Kit RUNNER = new Kit("bread*12,oak_log*4", "speed*1*30");
    static final Kit EMPTY = new Kit("", "");

    private static Identifier id(String name) {
        var id = Identifier.tryParse(name);
        if (id == null) throw new IllegalArgumentException("资源名称无效");
        return id;
    }
    private static int number(String text, int max) {
        try {
            int n = Integer.parseInt(text.trim());
            if (n > 0 && n <= max) return n;
        } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("数值范围为 1 至 " + max);
    }
    private static List<String[]> entries(String raw, int limit, int fields) {
        if (raw.isBlank()) return List.of();
        var tokens = raw.replace('，', ',').split(",", -1);
        if (tokens.length > limit || raw.length() > 400) throw new IllegalArgumentException("最多 " + limit + " 项，限 400 字");
        List<String[]> result = new ArrayList<>();
        for (String token : tokens) {
            if (token.isBlank()) continue; // Preserve empty editor slots without granting an item.
            var parts = token.trim().replace('×','*').split("\\*", -1);
            if (parts.length > fields || parts[0].isBlank()) throw new IllegalArgumentException("请按示例填写，用逗号分隔");
            result.add(parts);
        }
        return result;
    }
    List<ItemStack> stacks() {
        var result = new ArrayList<ItemStack>();
        for (String[] e : entries(items, 24, 2)) {
            var key = id(e[0]);
            if (!BuiltInRegistries.ITEM.containsKey(key) || BuiltInRegistries.ITEM.getValue(key) == Items.AIR)
                throw new IllegalArgumentException("未知物品 " + key);
            var stack = new ItemStack(BuiltInRegistries.ITEM.getValue(key));
            stack.setCount(e.length == 1 ? 1 : number(e[1], stack.getMaxStackSize()));
            result.add(stack);
        }
        return result;
    }
    List<MobEffectInstance> buffs() {
        List<MobEffectInstance> result = new ArrayList<>();
        for (String[] e : entries(effects, 12, 3)) {
            var effect = BuiltInRegistries.MOB_EFFECT.get(id(e[0]))
                .orElseThrow(() -> new IllegalArgumentException("未知效果 " + e[0]));
            int level = e.length >= 2 ? number(e[1], 255) : 1;
            int duration = e.length == 3 ? number(e[2], 432000) : 60;
            result.add(new MobEffectInstance(effect, duration * 20, level - 1));
        }
        return result;
    }
    Kit check() { stacks(); buffs(); return this; }
    void give(ServerPlayer player) {
        // #if 3
        stacks().forEach(stack -> player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY));
        // #else
        stacks().forEach(player.getInventory()::placeItemBackInInventory);
        // #end
        buffs().forEach(player::addEffect);
    }
}
