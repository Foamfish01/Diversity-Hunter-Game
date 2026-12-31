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
    @org.spongepowered.asm.mixin.Unique private boolean dhg$warmed;
    @org.spongepowered.asm.mixin.Unique private boolean dhg$configured;

    // Stage textures and item names over several frames after entering the first world.
    @Inject(method="tick", at=@At("TAIL"))
    private void dhg$prepare(CallbackInfo ci) {
        if (!dhg$configured) {
            dhg.client.HudStyle.initialize(Minecraft.getInstance().gameDirectory.toPath());
            dhg$configured=true;
        }
        if (Minecraft.getInstance().player != null) dhg.client.XaeroLink.init();
        if (!dhg$warmed && Minecraft.getInstance().player != null)
            dhg$warmed = HunterHud.warmAssets();
    }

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
    @Inject(method="handleClearDialog", at=@At("HEAD"))
    private void dhg$close(net.minecraft.network.protocol.common.ClientboundClearDialogPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if ((Object)this != mc.getConnection()) return;
            // #if 2
            if (mc.gui.screen() instanceof HunterHud hud) hud.onClose();
            // #else
            if (mc.screen instanceof HunterHud hud) hud.onClose();
            // #end
        });
    }
    @Inject(method="handleShowDialog", at=@At("HEAD"), cancellable=true)
    private void dhg$hud(ClientboundShowDialogPacket packet, CallbackInfo ci) {
        if (!(packet.dialog().value() instanceof MultiActionDialog page) || !HunterHud.accepts(page)) return;
        ci.cancel();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null && (Object)this == mc.getConnection()) {
                // #if 2
                if (HunterHud.applyUpdate(mc.gui.screen(),page)) return;
                mc.gui.setScreen(new HunterHud(page));
                // #else
                if (HunterHud.applyUpdate(mc.screen,page)) return;
                mc.setScreen(new HunterHud(page));
                // #end
            }
        });
    }
}

@Mixin(net.minecraft.world.entity.player.Player.class)
abstract class NameTagHook {
    @Inject(method="getDisplayName",at=@At("RETURN"),cancellable=true)
    private void dhg$nametag(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.network.chat.Component> cir){
        if(!((Object)this instanceof net.minecraft.client.player.AbstractClientPlayer player))return;
        int id=dhg.client.TeamNames.displayRole(player.getScoreboardName());
        if(id!=0)cir.setReturnValue(dhg.client.TeamNames.tint(cir.getReturnValue(),id));
    }
}

@Mixin(net.minecraft.client.multiplayer.chat.ChatListener.class)
abstract class ChatNameHook {
    // Decorate only the display binding. The signed message and its sender are untouched.
    @ModifyVariable(method="handlePlayerChatMessage",at=@At("HEAD"),argsOnly=true)
    private net.minecraft.network.chat.ChatType.Bound dhg$chatName(
            net.minecraft.network.chat.ChatType.Bound binding,
            net.minecraft.network.chat.PlayerChatMessage message,com.mojang.authlib.GameProfile sender,
            net.minecraft.network.chat.ChatType.Bound original){
        int id=dhg.client.TeamNames.displayRole(sender.name());
        if(id==0)return binding;
        return new net.minecraft.network.chat.ChatType.Bound(binding.chatType(),
                dhg.client.TeamNames.tint(binding.name(),id),binding.targetName());
    }
}

// Xaero's nearby-entity radar can display sneaking teammates separately from our tracker.
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets="xaero.hud.minimap.radar.state.RadarStateUpdater",remap=false)
abstract class XaeroRadarHook {
    @Redirect(method="update",require=0,remap=false,at=@At(value="INVOKE",remap=false,
            target="Lnet/minecraft/client/multiplayer/ClientLevel;entitiesForRendering()Ljava/lang/Iterable;"))
    private Iterable<net.minecraft.world.entity.Entity> dhg$radar(net.minecraft.client.multiplayer.ClientLevel level){
        var entities=level.entitiesForRendering();
        if(level.getScoreboard().getPlayerTeam("dhg_bearings")==null)return entities;
        return com.google.common.collect.Iterables.filter(entities,
            entity->!(entity instanceof net.minecraft.world.entity.player.Player p) || !dhg.client.TeamNames.hidden(p));
    }
}

@Mixin(net.minecraft.client.gui.components.PlayerTabOverlay.class)
abstract class TabNameHook {
    // Only the name's alpha test changes. Spectator sorting and scoring keep their vanilla rules.
    // #if 4
    @Redirect(method="extractContents",
    // #else
    @Redirect(method="extractRenderState",
    // #end
        at=@At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/PlayerInfo;getGameMode()Lnet/minecraft/world/level/GameType;",ordinal=0))
    private net.minecraft.world.level.GameType dhg$opaqueName(net.minecraft.client.multiplayer.PlayerInfo info){
        var mode=info.getGameMode();
        if(mode==net.minecraft.world.level.GameType.SPECTATOR && dhg.client.TeamNames.displayRole(info.getProfile().name())>=3)
            return net.minecraft.world.level.GameType.SURVIVAL;
        return mode;
    }

    // The vanilla limit cuts off eliminated runners first in a 100-player round.
    @ModifyConstant(method="getPlayerInfos",constant=@Constant(longValue=80L))
    private long dhg$rosterLimit(long original){
        var level=Minecraft.getInstance().level;
        return level!=null && level.getScoreboard().getPlayerTeam("dhg_bearings")!=null?100L:original;
    }

    @Inject(method="getNameForDisplay",at=@At("RETURN"),cancellable=true)
    private void dhg$listName(net.minecraft.client.multiplayer.PlayerInfo info,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.network.chat.Component> cir){
        int id=dhg.client.TeamNames.displayRole(info.getProfile().name());
        if(id!=0)cir.setReturnValue(dhg.client.TeamNames.tint(cir.getReturnValue(),id));
    }
}

@Mixin(net.minecraft.client.gui.components.BossHealthOverlay.class)
abstract class MatchBarHook {
    @Redirect(method="extractRenderState",at=@At(value="INVOKE",target="Ljava/util/Map;values()Ljava/util/Collection;"))
    private java.util.Collection<?> dhg$tabSpace(java.util.Map<java.util.UUID,?> events){
        if(!Minecraft.getInstance().options.keyPlayerList.isDown() || !events.containsKey(dhg.Game.MATCH_BAR))
            return events.values();
        var copy=new java.util.LinkedHashMap<>(events);
        copy.remove(dhg.Game.MATCH_BAR);
        return copy.values();
    }
}

// Vanilla hides the player list in a solo world. Keep its own key mapping and rendering.
@Mixin(
    // #if 4
    net.minecraft.client.gui.components.PlayerTabOverlay.class
    // #else
    // #if 2
    net.minecraft.client.gui.Hud.class
    // #else
    net.minecraft.client.gui.Gui.class
    // #end
    // #end
)
abstract class SoloTabHook {
    // #if 4
    @Redirect(method="extractRenderState",at=@At(value="INVOKE",target="Lnet/minecraft/client/Minecraft;isLocalServer()Z"))
    // #else
    @Redirect(method="extractTabList",at=@At(value="INVOKE",target="Lnet/minecraft/client/Minecraft;isLocalServer()Z"))
    // #end
    private boolean dhg$hideSolo(Minecraft client){
        return client.isLocalServer() && (client.player==null || dhg.client.TeamNames.displayRole(client.player.getScoreboardName())==0);
    }
}

@Mixin(
    // #if 2
    net.minecraft.client.gui.Hud.class
    // #else
    net.minecraft.client.gui.Gui.class
    // #end
)
abstract class BearingHook {
    @Inject(method="extractRenderState",at=@At("TAIL"))
    private void dhg$compass(net.minecraft.client.gui.GuiGraphicsExtractor graphics,
            // #if 4
            // #else
            net.minecraft.client.DeltaTracker delta,
            // #end
            CallbackInfo ci){
        dhg.client.CompassHud.draw(graphics);
    }
}
