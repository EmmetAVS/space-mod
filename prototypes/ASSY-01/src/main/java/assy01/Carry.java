package assy01;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.joml.Quaternionf;

/** What server and client say to each other about players on a held craft. */
public final class Carry {
    /**
     * Where a craft is now and how it lies. With {@code carried}, the player it is sent to is on it and moves
     * by {@code delta}, in the same instant as the craft, and says so. {@code number} counts what this player has
     * been told, for {@link Heard}.
     */
    public record Pose(int craft, Vec3 center, Quaternionf attitude, boolean carried, Vec3 delta, int epoch,
            int number)
            implements CustomPacketPayload {
        public static final Type<Pose> TYPE = named("pose");
        static final StreamCodec<RegistryFriendlyByteBuf, Pose> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVarInt(p.craft);
            buffer.writeVec3(p.center);
            buffer.writeQuaternion(p.attitude);
            buffer.writeBoolean(p.carried);
            buffer.writeVec3(p.delta);
            buffer.writeVarInt(p.epoch);
            buffer.writeVarInt(p.number);
        }, buffer -> new Pose(buffer.readVarInt(), buffer.readVec3(), buffer.readQuaternion(), buffer.readBoolean(),
                buffer.readVec3(), buffer.readVarInt(), buffer.readVarInt()));

        @Override
        public Type<Pose> type() {
            return TYPE;
        }
    }

    /**
     * The player stays at {@code at} for at least {@code ticks} ticks, and, if {@code craft} is not 0, until
     * that craft is there to stand on.
     */
    public record Hold(int craft, Vec3 at, int ticks) implements CustomPacketPayload {
        public static final Type<Hold> TYPE = named("hold");
        static final StreamCodec<RegistryFriendlyByteBuf, Hold> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVarInt(p.craft);
            buffer.writeVec3(p.at);
            buffer.writeVarInt(p.ticks);
        }, buffer -> new Hold(buffer.readVarInt(), buffer.readVec3(), buffer.readVarInt()));

        @Override
        public Type<Hold> type() {
            return TYPE;
        }
    }

    /** The server puts the player somewhere next: what was still to be carried no longer is. */
    public record Dropped(int epoch) implements CustomPacketPayload {
        public static final Type<Dropped> TYPE = named("dropped");
        static final StreamCodec<RegistryFriendlyByteBuf, Dropped> CODEC = StreamCodec.of(
                (buffer, p) -> buffer.writeVarInt(p.epoch), buffer -> new Dropped(buffer.readVarInt()));

        @Override
        public Type<Dropped> type() {
            return TYPE;
        }
    }

    /** From the client: it has moved its player by {@code delta}; what it sends from now on includes that. */
    public record Carried(Vec3 delta, int epoch) implements CustomPacketPayload {
        public static final Type<Carried> TYPE = named("carried");
        static final StreamCodec<RegistryFriendlyByteBuf, Carried> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVec3(p.delta);
            buffer.writeVarInt(p.epoch);
        }, buffer -> new Carried(buffer.readVec3(), buffer.readVarInt()));

        @Override
        public Type<Carried> type() {
            return TYPE;
        }
    }

    /**
     * From the client: its crafts are now where the poses up to {@code number} put them, and what it sends from
     * now on was worked out against that.
     */
    public record Heard(int number) implements CustomPacketPayload {
        public static final Type<Heard> TYPE = named("heard");
        static final StreamCodec<RegistryFriendlyByteBuf, Heard> CODEC = StreamCodec.of(
                (buffer, p) -> buffer.writeVarInt(p.number), buffer -> new Heard(buffer.readVarInt()));

        @Override
        public Type<Heard> type() {
            return TYPE;
        }
    }

    /** Set by the client, so that registering here loads no client class on a server. */
    public static volatile Consumer<CustomPacketPayload> onClient = payload -> {};
    private static final BiConsumer<ServerPlayer, Carried> ON_SERVER =
            (player, message) -> Aboard.carried(player, message.delta(), message.epoch());

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Assy01.MOD_ID, path));
    }

    @EventBusSubscriber(modid = Assy01.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar("1").optional();
            registrar.playToClient(Pose.TYPE, Pose.CODEC, (p, context) -> onClient.accept(p));
            registrar.playToClient(Hold.TYPE, Hold.CODEC, (p, context) -> onClient.accept(p));
            registrar.playToClient(Dropped.TYPE, Dropped.CODEC, (p, context) -> onClient.accept(p));
            registrar.playToServer(Carried.TYPE, Carried.CODEC, (p, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    ON_SERVER.accept(player, p);
                }
            });
        }

        @SubscribeEvent
        static void registerHeard(RegisterPayloadHandlersEvent event) {
            event.registrar("1").optional().playToServer(Heard.TYPE, Heard.CODEC, (p, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    Aboard.heard(player, p.number());
                }
            });
        }

        private Registration() {}
    }

    private Carry() {}
}
