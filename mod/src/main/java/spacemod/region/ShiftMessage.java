package spacemod.region;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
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
 * it can move them all within one frame and blend nothing. For drawing and keeping pace only.
 *
 * @param region what the region stands for from now on, or empty where there is none. It has to come
 *     with the velocities that are measured in it: a tick of the client can come before the
 *     {@link RegionMessage} that follows the chunks
 */
public record ShiftMessage(List<Moved> moved, Optional<RegionMessage.Content> region) implements CustomPacketPayload {
    /**
     * @param shift how far it has moved, in blocks
     * @param faster how its velocity has changed, in blocks a tick
     * @param told what Minecraft's next message of its movement is relative to
     */
    public record Moved(int entity, Vec3 shift, Vec3 faster, Vec3 told) {}

    public static final Type<ShiftMessage> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "shift"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShiftMessage> CODEC = StreamCodec.of(
            (buffer, message) -> {
                buffer.writeCollection(message.moved, (b, moved) -> {
                    b.writeVarInt(moved.entity);
                    b.writeVec3(moved.shift);
                    b.writeVec3(moved.faster);
                    b.writeVec3(moved.told);
                });
                ByteBufCodecs.optional(RegionMessage.CONTENT).encode(buffer, message.region);
            },
            buffer -> new ShiftMessage(buffer.readCollection(ArrayList::new,
                    b -> new Moved(b.readVarInt(), b.readVec3(), b.readVec3(), b.readVec3())),
                    ByteBufCodecs.optional(RegionMessage.CONTENT).decode(buffer)));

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
