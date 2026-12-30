package dhg.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dhg.client.HunterHud;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.server.dialog.MultiActionDialog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class HotkeyHook {
    @Inject(method="keyPress", at=@At("HEAD"), cancellable=true)
    private void dhg$key(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (action != 1 || event.key() != 72 || event.modifiers() != 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        // #if 2
        if (mc.gui.screen() != null) return;
        // #else
        if (mc.screen != null) return;
        // #end
        // #if 3
        if (InputConstants.isKeyDown(292)) return;
        // #else
        if (InputConstants.isKeyDown(mc.getWindow(), 292)) return;
        // #end
        mc.getConnection().sendCommand("dhg hud");
        ci.cancel();
    }
}

@Mixin(ClientCommonPacketListenerImpl.class)
abstract class HudHook {
    @Inject(method="handleShowDialog", at=@At("HEAD"), cancellable=true)
    private void dhg$hud(ClientboundShowDialogPacket packet, CallbackInfo ci) {
        if (!(packet.dialog().value() instanceof MultiActionDialog page) || !HunterHud.accepts(page)) return;
        ci.cancel();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null && (Object)this == mc.getConnection()) {
                // #if 2
                mc.gui.setScreen(new HunterHud(page));
                // #else
                mc.setScreen(new HunterHud(page));
                // #end
            }
        });
    }
}
