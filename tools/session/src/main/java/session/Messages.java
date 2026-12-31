package session;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The tool's messages between server and clients: a kind, and JSON. */
public final class Messages {
    public record ToClient(String kind, String json) implements CustomPacketPayload {
        static final Type<ToClient> TYPE = payloadType("to_client");
        static final StreamCodec<RegistryFriendlyByteBuf, ToClient> CODEC = StreamCodec.of(
                (buffer, m) -> buffer.writeUtf(m.kind).writeUtf(m.json, 1 << 18),
                buffer -> new ToClient(buffer.readUtf(), buffer.readUtf(1 << 18)));

        @Override
        public Type<ToClient> type() {
            return TYPE;
        }
    }

    public record ToServer(String kind, String json) implements CustomPacketPayload {
        static final Type<ToServer> TYPE = payloadType("to_server");
        static final StreamCodec<RegistryFriendlyByteBuf, ToServer> CODEC = StreamCodec.of(
                (buffer, m) -> buffer.writeUtf(m.kind).writeUtf(m.json),
                buffer -> new ToServer(buffer.readUtf(), buffer.readUtf()));

        @Override
        public Type<ToServer> type() {
            return TYPE;
        }
    }

    /** What the panel shows. {@code rating} is the question asked now, or empty. */
    public record Panel(int number, int total, String title, String watch, String text, int secondsLeft,
            boolean paused, String rating, boolean finished) {}

    /** What the clients record from now on, and under which step. */
    public record Record(int step, int attempt, boolean on, int renderDistance, boolean uncapped) {}

    /** The recording that the session chose, for the clients. */
    public record Config(int frames, int drawn, boolean input, double before, int perSecond, String[] types) {}

    /** A thing to point at or to follow: an entity's number, or a place; neither ends it. */
    public record Aim(int entity, double[] place, boolean arrow, boolean follow) {}

    public record Shots(String label, View[] views) {}

    /** What {@link Hands} asks of a client. */
    public record Do(String what, String name, int ticks, float yaw, float pitch, int entity, double[] place,
            int[] block, int side) {}

    /** A key of the session, pressed at {@code t}. */
    public record Key(String action, int value, double t) {}

    /** When a note's chat was opened and when it was sent. */
    public record Typed(double opened, double sent) {}

    public static final Gson GSON = new Gson();

    // Set by the classes that listen, so that registering here loads no client class on a server.
    public static volatile BiConsumer<String, String> onClient = (kind, json) -> {};
    static volatile Listener onServer = (player, kind, json) -> {};

    interface Listener {
        void accept(ServerPlayer player, String kind, String json);
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SessionMod.ID, path));
    }

    /** Whether the player has a client that listens; a simulated player has none. */
    static boolean hears(ServerPlayer player) {
        return player != null && !player.hasDisconnected() && player.connection.hasChannel(ToClient.TYPE);
    }

    static void send(ServerPlayer player, String kind, Object message) {
        if (hears(player)) {
            PacketDistributor.sendToPlayer(player, new ToClient(kind, GSON.toJson(message)));
        }
    }

    public static void toServer(String kind, Object message) {
        PacketDistributor.sendToServer(new ToServer(kind, GSON.toJson(message)));
    }

    public static JsonObject parse(String json) {
        return GSON.fromJson(json, JsonObject.class);
    }

    @EventBusSubscriber(modid = SessionMod.ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar("1").optional();
            registrar.playToClient(ToClient.TYPE, ToClient.CODEC, (m, context) -> onClient.accept(m.kind, m.json));
            registrar.playToServer(ToServer.TYPE, ToServer.CODEC, (m, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    onServer.accept(player, m.kind, m.json);
                }
            });
        }

        private Registration() {}
    }

    private Messages() {}
}
