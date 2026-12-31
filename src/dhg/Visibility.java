package dhg;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffects;

/** Shared by the server feed, item compass and local entity radar. */
public final class Visibility {
    private Visibility(){}
    public static boolean hidden(Player p){
        return !p.isAlive() || p.isSpectator() || p.isShiftKeyDown() || p.isCrouching()
            || p.isInvisible() || p.hasEffect(MobEffects.INVISIBILITY);
    }
}
