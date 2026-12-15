package spacemod.craft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import spacemod.SpaceMod;

/**
 * A client asking to sit in a seat. Seats are picked on the client, because vanilla picks entities
 * by one axis-aligned box; both fields are untrusted and the server decides.
 *
 * @param entityId network ID of the craft entity
 */
public record SeatRequest(int entityId, int seat) implements CustomPacketPayload {
    public static final Type<SeatRequest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "seat_request"));
    static final StreamCodec<ByteBuf, SeatRequest> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SeatRequest::entityId,
            ByteBufCodecs.VAR_INT, SeatRequest::seat,
            SeatRequest::new);

    @Override
    public Type<SeatRequest> type() {
        return TYPE;
    }

    /** Acts on a request from {@code player}, on the server thread. Returns whether they were seated. */
    public boolean handle(ServerPlayer player) {
        return player.serverLevel().getEntity(entityId) instanceof CraftEntity craft
                && craft.request(player, seat) == null;
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToServer(TYPE, CODEC, (request, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    request.handle(player);
                }
            });
        }

        private Registration() {}
    }
}
