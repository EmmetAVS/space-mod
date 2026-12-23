package region02.net;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import spacemod.SpaceMod;

/** The prototype's messages between server and clients. */
public final class Payloads {
    /**
     * The receiving player, or their craft, changed frame. {@code velocity} (blocks per tick) is to be added to the
     * receiving player's own if they are floating. With {@code world}, the client also shifts those
     * craft and players by {@code shift} now, so that nothing is blended.
     */
    public record Shift(double sx, double sy, double sz, double vx, double vy, double vz, boolean world,
            List<Integer> craft, List<Integer> players) implements CustomPacketPayload {
        public static final Type<Shift> TYPE = payloadType("shift");
        static final StreamCodec<RegistryFriendlyByteBuf, Shift> CODEC = StreamCodec.of((buffer, p) -> {
            for (double value : new double[] {p.sx, p.sy, p.sz, p.vx, p.vy, p.vz}) {
                buffer.writeDouble(value);
            }
            buffer.writeBoolean(p.world);
            buffer.writeCollection(p.craft, (b, id) -> b.writeInt(id));
            buffer.writeCollection(p.players, (b, id) -> b.writeInt(id));
        }, buffer -> new Shift(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                buffer.readDouble(), buffer.readDouble(), buffer.readBoolean(),
                buffer.readCollection(ArrayList::new, ByteBuf::readInt),
                buffer.readCollection(ArrayList::new, ByteBuf::readInt)));

        @Override
        public Type<Shift> type() {
            return TYPE;
        }
    }

    /** What the session panel shows. */
    public record Step(int number, int total, String title, String text, int secondsLeft, boolean paused,
            boolean rating, boolean finished) implements CustomPacketPayload {
        public static final Type<Step> TYPE = payloadType("session_step");
        static final StreamCodec<RegistryFriendlyByteBuf, Step> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVarInt(p.number);
            buffer.writeVarInt(p.total);
            buffer.writeUtf(p.title);
            buffer.writeUtf(p.text);
            buffer.writeVarInt(p.secondsLeft);
            buffer.writeBoolean(p.paused);
            buffer.writeBoolean(p.rating);
            buffer.writeBoolean(p.finished);
        }, buffer -> new Step(buffer.readVarInt(), buffer.readVarInt(), buffer.readUtf(), buffer.readUtf(),
                buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean()));

        @Override
        public Type<Step> type() {
            return TYPE;
        }
    }

    /** Starts a client's frame recording under {@code label}, or stops it. */
    public record Record(boolean start, String label) implements CustomPacketPayload {
        public static final Type<Record> TYPE = payloadType("record");
        static final StreamCodec<ByteBuf, Record> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Record::start, ByteBufCodecs.STRING_UTF8, Record::label, Record::new);

        @Override
        public Type<Record> type() {
            return TYPE;
        }
    }

    /** A session key pressed on a client. */
    public record Key(int action, int value) implements CustomPacketPayload {
        public static final int PAUSE = 0;
        public static final int REPEAT = 1;
        public static final int SKIP = 2;
        public static final int MARK = 3;
        public static final int RATE = 4;
        public static final Type<Key> TYPE = payloadType("session_key");
        static final StreamCodec<ByteBuf, Key> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Key::action, ByteBufCodecs.VAR_INT, Key::value, Key::new);

        @Override
        public Type<Key> type() {
            return TYPE;
        }
    }

    // Set by the client classes, so that registering here loads none of them on a server.
    public static volatile Consumer<Shift> onShift = p -> {};
    public static volatile Consumer<Step> onStep = p -> {};
    public static volatile Consumer<Record> onRecord = p -> {};
    /** Set by the server's session runner. */
    public static volatile java.util.function.BiConsumer<ServerPlayer, Key> onKey = (player, key) -> {};

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("region02", path));
    }

    /** Sends to a player whose client has the channel; game tests' players have none. */
    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload.type())) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar("1");
            registrar.playToClient(Shift.TYPE, Shift.CODEC, (p, context) -> onShift.accept(p));
            registrar.playToClient(Step.TYPE, Step.CODEC, (p, context) -> onStep.accept(p));
            registrar.playToClient(Record.TYPE, Record.CODEC, (p, context) -> onRecord.accept(p));
            registrar.playToServer(Key.TYPE, Key.CODEC, (p, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    onKey.accept(player, p);
                }
            });
        }

        private Registration() {}
    }

    private Payloads() {}
}
