package assy01.mixin;

import assy01.Aboard;
import assy01.Walls;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The server's check of a player's movement, for players on a held craft. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerMixin {
    @Shadow
    public ServerPlayer player;

    @WrapMethod(method = "handleMovePlayer")
    private void assy01$checked(ServerboundMovePlayerPacket packet, Operation<Void> original) {
        // Called first on the network's thread, which only passes it on.
        if (!player.server.isSameThread()) {
            original.call(packet);
            return;
        }
        Walls.checking(player);
        try {
            original.call(packet);
        } finally {
            Walls.checking(null);
        }
    }

    // What a client sends is counted from where it has the player: what it is still owed goes on top.
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getX(D)D"))
    private double assy01$x(ServerboundMovePlayerPacket packet, double otherwise, Operation<Double> original) {
        double x = original.call(packet, otherwise);
        return packet.hasPosition() ? x + Aboard.owed(player).x : x;
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getY(D)D"))
    private double assy01$y(ServerboundMovePlayerPacket packet, double otherwise, Operation<Double> original) {
        double y = original.call(packet, otherwise);
        return packet.hasPosition() ? y + Aboard.owed(player).y : y;
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getZ(D)D"))
    private double assy01$z(ServerboundMovePlayerPacket packet, double otherwise, Operation<Double> original) {
        double z = original.call(packet, otherwise);
        return packet.hasPosition() ? z + Aboard.owed(player).z : z;
    }

    // Every place where a movement is refused and the player put back. The game logs only some of them.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V"))
    private void assy01$pulledBack(ServerboundMovePlayerPacket packet, CallbackInfo info) {
        Aboard.pulledBack(player);
    }

    @Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"))
    private void assy01$teleported(double x, double y, double z, float yRot, float xRot, Set<RelativeMovement> relative,
            CallbackInfo info) {
        Aboard.teleported(player);
    }

    @Inject(method = "noBlocksAround", at = @At("HEAD"), cancellable = true)
    private void assy01$onCraft(Entity entity, CallbackInfoReturnable<Boolean> info) {
        if (Walls.under(entity)) {
            info.setReturnValue(false);
        }
    }
}
