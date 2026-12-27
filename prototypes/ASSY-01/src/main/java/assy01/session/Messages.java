package assy01.session;

import assy01.Assy01;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The session's two messages: what the panel shows, and which key was pressed. */
public final class Messages {
    public record Panel(int number, int total, String title, String text, int left, boolean paused, boolean rating,
            boolean finished) implements CustomPacketPayload {
        public static final Type<Panel> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(Assy01.MOD_ID, "panel"));
        static final StreamCodec<RegistryFriendlyByteBuf, Panel> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVarInt(p.number);
            buffer.writeVarInt(p.total);
            buffer.writeUtf(p.title);
            buffer.writeUtf(p.text);
            buffer.writeVarInt(p.left);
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

    public record Key(int action, int value) implements CustomPacketPayload {
        public static final int PAUSE = 0;
        public static final int REPEAT = 1;
        public static final int SKIP = 2;
        public static final int MARK = 3;
        public static final int RATE = 4;
        public static final Type<Key> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Assy01.MOD_ID, "key"));
        static final StreamCodec<RegistryFriendlyByteBuf, Key> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVarInt(p.action);
            buffer.writeVarInt(p.value);
        }, buffer -> new Key(buffer.readVarInt(), buffer.readVarInt()));

        @Override
        public Type<Key> type() {
            return TYPE;
        }
    }

    /** Set by the client's panel, so that registering here loads no client class on a server. */
    public static volatile Consumer<Panel> onPanel = panel -> {};
    static volatile BiConsumer<ServerPlayer, Key> onKey = (player, key) -> {};

    public static void send(ServerPlayer player, Panel panel) {
        if (player.connection.hasChannel(Panel.TYPE)) {
            PacketDistributor.sendToPlayer(player, panel);
        }
    }

    @EventBusSubscriber(modid = Assy01.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar("1").optional();
            registrar.playToClient(Panel.TYPE, Panel.CODEC, (p, context) -> onPanel.accept(p));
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
