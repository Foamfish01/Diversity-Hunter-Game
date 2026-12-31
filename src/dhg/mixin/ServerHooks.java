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
    // Empty servers can return early after tickConnection(). Keep the match clock paused there.
    @Inject(method="tickServer", at=@At("RETURN"))
    private void dhg$restart(CallbackInfo ci) { Game.get((MinecraftServer)(Object)this).tickRestart(); }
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
        var global=Commands.argument("message",net.minecraft.commands.arguments.MessageArgument.message())
            .executes(ctx -> {
                var sender=ctx.getSource().getPlayerOrException();
                net.minecraft.commands.arguments.MessageArgument.resolveChatMessage(ctx,"message",
                    message -> Game.broadcastAll(sender,message));
                return 1;
            });
        for (String alias : java.util.List.of("g","all"))
            if (dispatcher.getRoot().getChild(alias)==null) dispatcher.register(Commands.literal(alias).then(global));
        for (String root : java.util.List.of("polaris","dhg")) dispatcher.register(Commands.literal(root)
            .executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                Game.of(p).show(p, false);
                return 1;
            }).then(Commands.literal("all").then(global))
            .then(Commands.literal("hud").executes(ctx -> {
                var p = ctx.getSource().getPlayerOrException();
                Game.of(p).show(p, true);
                return 1;
            })));
    }
}

// Restrict the final recipient list, after normal validation, filtering and server chat events.
@Mixin(net.minecraft.server.players.PlayerList.class)
abstract class TeamChatHook {
    @Inject(method="remove", at=@At("HEAD"))
    private void dhg$leave(ServerPlayer player, CallbackInfo ci) { Game.leave(player); }

    @Redirect(method="broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Ljava/util/function/Predicate;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V",
        at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;sendChatMessage(Lnet/minecraft/network/chat/OutgoingChatMessage;ZLnet/minecraft/network/chat/ChatType$Bound;)V"))
    private void dhg$deliver(ServerPlayer recipient,net.minecraft.network.chat.OutgoingChatMessage outgoing,
            boolean filter,net.minecraft.network.chat.ChatType.Bound binding,
            net.minecraft.network.chat.PlayerChatMessage message,java.util.function.Predicate<ServerPlayer> predicate,
            ServerPlayer sender,net.minecraft.network.chat.ChatType.Bound original) {
        if(sender!=null && binding.chatType().is(net.minecraft.network.chat.ChatType.CHAT)) {
            binding=Game.of(sender).teamMessage(sender,recipient,binding);
            if(binding==null)return;
        }
        recipient.sendChatMessage(outgoing,filter,binding);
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
