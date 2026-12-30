package world01.mixin;

import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import world01.server.Bundles;

/** While a crossing is made, what a rider is sent is collected instead, and then goes out as one. */
@Mixin(ServerCommonPacketListenerImpl.class)
abstract class ServerCommonPacketListenerMixin {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"), cancellable = true)
    private void world01$collect(Packet<?> packet, PacketSendListener listener, CallbackInfo info) {
        if (Bundles.take((ServerCommonPacketListenerImpl) (Object) this, packet, listener)) {
            info.cancel();
        }
    }
}
