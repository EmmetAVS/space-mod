package region04session;

import io.netty.buffer.ByteBuf;
import java.util.function.BiConsumer;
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

/** The session's messages between server and clients. */
public final class Messages {
    /** What the panel shows. */
    public record Panel(int number, int total, String title, String text, int secondsLeft, boolean paused,
            boolean rating, boolean finished) implements CustomPacketPayload {
        public static final Type<Panel> TYPE = payloadType("panel");
        static final StreamCodec<RegistryFriendlyByteBuf, Panel> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVarInt(p.number);
            buffer.writeVarInt(p.total);
            buffer.writeUtf(p.title);
            buffer.writeUtf(p.text);
            buffer.writeVarInt(p.secondsLeft);
            buffer.writeBoolean(p.paused);
            buffer.writeBoolean(p.rating);
            buffer.writeBoolean(p.finished);
        }, buffer -> new Panel(buffer.readVarInt(), buffer.readVarInt(), buffer.readUtf(), buffer.readUtf(),
                buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean()));

        @Override
        public Type<Panel> type() {
            return TYPE;
        }
    }

    /** Records every frame under a label, or stops if it is empty; and the video settings of the step. */
    public record Record(String label, int renderDistance, boolean uncapped) implements CustomPacketPayload {
        public static final Type<Record> TYPE = payloadType("record");
        static final StreamCodec<ByteBuf, Record> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8,
                Record::label, ByteBufCodecs.VAR_INT, Record::renderDistance, ByteBufCodecs.BOOL, Record::uncapped,
                Record::new);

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
        public static final Type<Key> TYPE = payloadType("key");
        static final StreamCodec<ByteBuf, Key> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Key::action, ByteBufCodecs.VAR_INT, Key::value, Key::new);

        @Override
        public Type<Key> type() {
            return TYPE;
        }
    }

    // Set by the client classes, so that registering here loads none of them on a server.
    public static volatile Consumer<Panel> onPanel = p -> {};
    public static volatile Consumer<Record> onRecord = p -> {};
    static volatile BiConsumer<ServerPlayer, Key> onKey = (player, key) -> {};

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SessionMod.ID, path));
    }

    /** Sends to a player whose client has the channel; the rehearsal's players have none. */
    static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player != null && player.connection.hasChannel(payload.type())) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    @EventBusSubscriber(modid = SessionMod.ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar("1");
            registrar.playToClient(Panel.TYPE, Panel.CODEC, (p, context) -> onPanel.accept(p));
            registrar.playToClient(Record.TYPE, Record.CODEC, (p, context) -> onRecord.accept(p));
            registrar.playToServer(Key.TYPE, Key.CODEC, (p, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    onKey.accept(player, p);
                }
            });
        }

        private Registration() {}
    }

    private Messages() {}
}
