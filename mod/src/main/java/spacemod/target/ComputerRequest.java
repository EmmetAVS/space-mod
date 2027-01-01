package spacemod.target;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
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
 * What a pilot does at the navigation computer.
 *
 * @param entityId of the craft they pilot
 * @param target for {@link Action#MARK}, {@link Action#UNMARK} and {@link Action#PRIMARY}
 */
public record ComputerRequest(int entityId, Action action, Optional<UUID> target) implements CustomPacketPayload {
    public enum Action {
        OPEN, CLOSE, MARK, UNMARK, PRIMARY, CLEAR
    }

    public static final Type<ComputerRequest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "computer"));
    private static final StreamCodec<ByteBuf, ComputerRequest> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ComputerRequest::entityId,
            ByteBufCodecs.VAR_INT.map(i -> Action.values()[i], Action::ordinal), ComputerRequest::action,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), ComputerRequest::target,
            ComputerRequest::new);

    @Override
    public Type<ComputerRequest> type() {
        return TYPE;
    }

    /** Server-thread entry point shared with the game tests. Whether it was accepted. */
    public boolean handle(ServerPlayer player) {
        return Targets.handle(player, this);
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
