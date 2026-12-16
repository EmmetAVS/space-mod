package spacemod.clock;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import spacemod.SpaceMod;
import spacemod.space.SpaceDimension;

/**
 * Tells clients the world clock, for drawing only (FLY-01 R5). Sent once a server tick, frozen or
 * not, to the players in the space dimension. There is no packet in the other direction.
 */
public record ClockSync(long micros) implements CustomPacketPayload {
    public static final Type<ClockSync> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "clock"));
    public static final StreamCodec<ByteBuf, ClockSync> CODEC =
            ByteBufCodecs.VAR_LONG.map(ClockSync::new, ClockSync::micros);

    // Client side. Plain fields, so that registering the handler loads no client classes.
    private static volatile ClockSync received;

    /** The newest value received, or null since the last {@link #forget}. */
    public static ClockSync received() {
        return received;
    }

    public static void forget() {
        received = null;
    }

    @Override
    public Type<ClockSync> type() {
        return TYPE;
    }

    static void send(MinecraftServer server) {
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        if (space == null || space.players().isEmpty()) {
            return;
        }
        ClockSync packet = new ClockSync(WorldClock.of(server).micros());
        for (ServerPlayer player : space.players()) {
            // Not every connection has the channel; game tests log players in without one.
            if (player.connection.hasChannel(TYPE)) {
                PacketDistributor.sendToPlayer(player, packet);
            }
        }
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(TYPE, CODEC, (packet, context) -> received = packet);
        }

        private Registration() {}
    }
}
