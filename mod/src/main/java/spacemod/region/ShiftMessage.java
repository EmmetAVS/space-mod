package spacemod.region;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import spacemod.SpaceMod;

/**
 * Tells a client that a transfer has just moved these entities, each with whatever rides it, so that
 * it can move them all within one frame and blend nothing. For drawing only.
 */
public record ShiftMessage(List<Moved> moved) implements CustomPacketPayload {
    /**
     * @param shift how far it has moved, in blocks
     * @param faster how its velocity has changed, in blocks a tick
     */
    public record Moved(int entity, Vec3 shift, Vec3 faster) {}

    public static final Type<ShiftMessage> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "shift"));
    static final StreamCodec<RegistryFriendlyByteBuf, ShiftMessage> CODEC = StreamCodec.of(
            (buffer, message) -> buffer.writeCollection(message.moved, (b, moved) -> {
                b.writeVarInt(moved.entity);
                b.writeVec3(moved.shift);
                b.writeVec3(moved.faster);
            }),
            buffer -> new ShiftMessage(buffer.readCollection(ArrayList::new,
                    b -> new Moved(b.readVarInt(), b.readVec3(), b.readVec3()))));

    /** Set by the client's own classes, so that registering here loads none of them on a server. */
    public static volatile Consumer<ShiftMessage> onReceived = message -> {};

    @Override
    public Type<ShiftMessage> type() {
        return TYPE;
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(TYPE, CODEC, (message, context) -> onReceived.accept(message));
        }

        private Registration() {}
    }
}
