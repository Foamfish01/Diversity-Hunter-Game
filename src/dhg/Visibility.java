package dhg;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffects;

/** Shared by the server feed, item compass and local entity radar. */
public final class Visibility {
    private Visibility(){}
    public static boolean crouching(Player p){ return p.isShiftKeyDown() || p.isCrouching(); }
    public static boolean hidden(Player p, boolean revealed){
        return !p.isAlive() || p.isSpectator() || (!revealed && crouching(p))
            || p.isInvisible() || p.hasEffect(MobEffects.INVISIBILITY);
    }
}
