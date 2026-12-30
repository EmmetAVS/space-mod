package world01.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import world01.client.CrossingScreen;
import world01.client.Recorder;

/** Times a crossing's bundle, whole and by what its packets are. */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
    @WrapOperation(method = "handleBundlePacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"))
    private void world01$packet(Packet<?> packet, PacketListener listener, Operation<Void> original) {
        if (packet instanceof ClientboundRespawnPacket) {
            Recorder.time("respawn", () -> original.call(packet, listener));
        } else if (packet instanceof ClientboundLevelChunkWithLightPacket && CrossingScreen.crossing()) {
            Recorder.sum("chunks", () -> original.call(packet, listener));
        } else {
            original.call(packet, listener);
        }
    }

    @Inject(method = "handleBundlePacket", at = @At("RETURN"))
    private void world01$sums(ClientboundBundlePacket bundle, CallbackInfo info) {
        Recorder.sums();
    }
}
