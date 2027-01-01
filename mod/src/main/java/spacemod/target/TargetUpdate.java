package spacemod.target;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import spacemod.SpaceMod;
import spacemod.orbit.Vector3;

/**
 * Where a pilot's tracked contacts are from their craft, sent every tick while there is something to
 * show and once empty when that stops. The client cannot work this out: it has no state for what is far.
 *
 * @param tracked by channel
 * @param primary its channel, or -1 while nothing is tracked
 */
public record TargetUpdate(List<Tracked> tracked, int primary) implements CustomPacketPayload {
    /** @param channel 0 to 7 */
    public record Tracked(int channel, Content content) {
        static final StreamCodec<RegistryFriendlyByteBuf, Tracked> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Tracked::channel, Content.CODEC, Tracked::content, Tracked::new);
    }

    /**
     * @param t the universe time the other values are of
     * @param separation the target's position minus the observing craft's (m), in Minecraft's axes
     * @param relativeVelocity likewise (m/s)
     */
    public record Content(boolean player, UUID id, String name, long t, Vector3 separation,
            Vector3 relativeVelocity) {
        static final StreamCodec<RegistryFriendlyByteBuf, Content> CODEC = StreamCodec.of((buffer, content) -> {
            buffer.writeBoolean(content.player);
            UUIDUtil.STREAM_CODEC.encode(buffer, content.id);
            buffer.writeUtf(content.name);
            buffer.writeVarLong(content.t);
            write(buffer, content.separation);
            write(buffer, content.relativeVelocity);
        }, buffer -> new Content(buffer.readBoolean(), UUIDUtil.STREAM_CODEC.decode(buffer), buffer.readUtf(),
                buffer.readVarLong(), read(buffer), read(buffer)));

        private static void write(RegistryFriendlyByteBuf buffer, Vector3 v) {
            buffer.writeDouble(v.x());
            buffer.writeDouble(v.y());
            buffer.writeDouble(v.z());
        }

        private static Vector3 read(RegistryFriendlyByteBuf buffer) {
            return new Vector3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        }
    }

    public static final Type<TargetUpdate> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "target"));
    static final StreamCodec<RegistryFriendlyByteBuf, TargetUpdate> CODEC =
            StreamCodec.composite(Tracked.CODEC.apply(ByteBufCodecs.list()), TargetUpdate::tracked,
                    ByteBufCodecs.VAR_INT, TargetUpdate::primary, TargetUpdate::new);

    /** Set by the client's own classes, so that registering here loads none of them on a server. */
    public static volatile Consumer<TargetUpdate> onReceived = message -> {};

    @Override
    public Type<TargetUpdate> type() {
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
