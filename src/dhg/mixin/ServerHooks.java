package dhg.mixin;

import dhg.Game;
import net.minecraft.commands.Commands;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(MinecraftServer.class)
abstract class ServerHooks {
    @Inject(method="tickServer", at=@At("TAIL"))
    private void dhg$tick(CallbackInfo ci) { Game.get((MinecraftServer)(Object)this).tick(); }
    @Inject(method="stopServer", at=@At("HEAD"))
    private void dhg$stop(CallbackInfo ci) { Game.stop((MinecraftServer)(Object)this); }
}

@Mixin(Commands.class)
abstract class CommandHook {
    // #if 4
    @Inject(method="registerVanillaCommands", at=@At("TAIL"))
    private static void dhg$register(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher,
            Commands.CommandSelection selection, net.minecraft.commands.CommandBuildContext context, CallbackInfo ci) {
    // #else
    @Inject(method="<init>", at=@At("RETURN"))
    private void dhg$register(CallbackInfo ci) {
        var dispatcher = ((Commands)(Object)this).getDispatcher();
    // #end
        dispatcher.register(Commands.literal("dhg")
            .executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                Game.of(p).show(p, false);
                return 1;
            }).then(Commands.literal("hud").executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                Game.of(p).show(p, true);
                return 1;
            })));
    }
}

@Mixin(ServerCommonPacketListenerImpl.class)
abstract class DialogHook {
    @Shadow @Final protected MinecraftServer server;
    @Inject(method="handleCustomClickAction", at=@At("HEAD"), cancellable=true)
    private void dhg$button(ServerboundCustomClickActionPacket packet, CallbackInfo ci) {
        if (!packet.id().getNamespace().equals("diversityhunter")) return;
        ci.cancel();
        if ((Object)this instanceof ServerGamePacketListenerImpl connection) {
            String action = packet.id().getPath();
            if (action.length() > 96) return;
            server.execute(() -> Game.get(server).click(connection.player, action,
                packet.payload().orElse(null) instanceof CompoundTag data ? data : new CompoundTag()));
        }
    }
}

@Mixin(ServerPlayerGameMode.class)
abstract class CompassHook {
    @Inject(method="useItem", at=@At("HEAD"), cancellable=true)
    private void dhg$use(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                         CallbackInfoReturnable<InteractionResult> cir) {
        if (Game.of(player).use(player, stack)) cir.setReturnValue(InteractionResult.SUCCESS);
    }
}

@Mixin(ServerPlayer.class)
abstract class DeathHook {
    @Inject(method="die", at=@At("TAIL"))
    private void dhg$death(CallbackInfo ci) {
        var p = (ServerPlayer)(Object)this;
        if (p.isDeadOrDying()) Game.of(p).death(p);
    }
}

@Mixin(Entity.class)
abstract class PortalHook {
    @Unique private Level dhg$before;
    @Inject(method="handlePortal", at=@At("HEAD"))
    private void dhg$enter(CallbackInfo ci) {
        if ((Object)this instanceof ServerPlayer p) dhg$before = p.level();
    }
    @Inject(method="handlePortal", at=@At("RETURN"))
    private void dhg$exit(CallbackInfo ci) {
        if ((Object)this instanceof ServerPlayer p && dhg$before != null && dhg$before != p.level()) Game.of(p).portal(p);
        dhg$before = null;
    }
}

@Mixin(EnderDragon.class)
abstract class DragonHook {
    @Unique private boolean dhg$reported;
    @Inject(method="tickDeath", at=@At("HEAD"))
    private void dhg$dragon(CallbackInfo ci) {
        if (!dhg$reported && ((EnderDragon)(Object)this).level() instanceof ServerLevel world) {
            dhg$reported = true;
            Game.get(world.getServer()).dragon(world);
        }
    }
}
