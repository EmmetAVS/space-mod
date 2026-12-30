package world01.net;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import spacemod.SpaceMod;

/** The prototype's messages. The handlers are plain fields, so that a server loads no client classes. */
public final class Messages {
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("world01", name));
    }

    /**
     * About one crossing of the player's craft.
     *
     * @param phase {@link #SOON}, within 2 s; {@link #BEGIN} and {@link #END}, the first and last of what the
     *     crossing itself sends
     * @param lean whether the client makes graphics buffers only when it needs them
     */
    public record Crossing(int phase, int way, boolean toSpace, int number, UUID craft, boolean lean)
            implements CustomPacketPayload {
        public static final int SOON = 0;
        public static final int BEGIN = 1;
        public static final int END = 2;
        /** It was announced but is not coming. */
        public static final int OFF = 3;
        public static final Type<Crossing> TYPE = typeOf("crossing");
        static final StreamCodec<ByteBuf, Crossing> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Crossing::phase, ByteBufCodecs.VAR_INT, Crossing::way,
                ByteBufCodecs.BOOL, Crossing::toSpace, ByteBufCodecs.VAR_INT, Crossing::number,
                UUIDUtil.STREAM_CODEC, Crossing::craft, ByteBufCodecs.BOOL, Crossing::lean, Crossing::new);

        @Override
        public Type<Crossing> type() {
            return TYPE;
        }
    }

    /**
     * What the session's panel shows.
     *
     * @param renderDistance what the client sets, 0 to leave it; @param shoot whether it takes the view's pictures
     */
    public record Step(int number, int total, String title, String text, int secondsLeft, int flags,
            int renderDistance, String shoot) implements CustomPacketPayload {
        public static final int PAUSED = 1;
        public static final int RATING = 2;
        public static final int FINISHED = 4;
        /** The analysis looks at the frames sent while this is set. */
        public static final int RUNNING = 8;
        public static final Type<Step> TYPE = typeOf("step");
        static final StreamCodec<ByteBuf, Step> CODEC = StreamCodec.of((buf, s) -> {
            ByteBufCodecs.VAR_INT.encode(buf, s.number);
            ByteBufCodecs.VAR_INT.encode(buf, s.total);
            ByteBufCodecs.STRING_UTF8.encode(buf, s.title);
            ByteBufCodecs.STRING_UTF8.encode(buf, s.text);
            ByteBufCodecs.VAR_INT.encode(buf, s.secondsLeft);
            ByteBufCodecs.VAR_INT.encode(buf, s.flags);
            ByteBufCodecs.VAR_INT.encode(buf, s.renderDistance);
            ByteBufCodecs.STRING_UTF8.encode(buf, s.shoot);
        }, buf -> new Step(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf)));

        public boolean is(int flag) {
            return (flags & flag) != 0;
        }

        @Override
        public Type<Step> type() {
            return TYPE;
        }
    }

    /** A key pressed in the session. */
    public record Key(int action, int value) implements CustomPacketPayload {
        public static final int PAUSE = 0;
        public static final int REPEAT = 1;
        public static final int SKIP = 2;
        public static final int MARK = 3;
        public static final int RATE = 4;
        public static final Type<Key> TYPE = typeOf("key");
        static final StreamCodec<ByteBuf, Key> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Key::action, ByteBufCodecs.VAR_INT, Key::value, Key::new);

        @Override
        public Type<Key> type() {
            return TYPE;
        }
    }

    // Client side.
    public static Consumer<Crossing> onCrossing = message -> { };
    public static Consumer<Step> onStep = message -> { };
    // Server side.
    public static BiConsumer<ServerPlayer, Key> onKey = (player, key) -> { };

    public static void send(ServerPlayer player, CustomPacketPayload message) {
        // Not every connection has the channel; game tests log players in without one.
        if (player.connection.hasChannel(message.type())) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            PayloadRegistrar registrar = event.registrar("1");
            registrar.playToClient(Crossing.TYPE, Crossing.CODEC, (m, context) -> onCrossing.accept(m));
            registrar.playToClient(Step.TYPE, Step.CODEC, (m, context) -> onStep.accept(m));
            registrar.playToServer(Key.TYPE, Key.CODEC, (m, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    onKey.accept(player, m);
                }
            });
        }

        private Registration() {}
    }

    private Messages() {}
}
