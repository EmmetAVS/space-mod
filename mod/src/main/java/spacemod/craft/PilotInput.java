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
import spacemod.craft.math.Vec;

/** Held steering, one throttle press at most, and an optional engine toggle. */
public record PilotInput(int entityId, int steering, int throttleStep, boolean toggleEngine)
        implements CustomPacketPayload {
    public static final int PITCH_UP = 1;
    public static final int PITCH_DOWN = 1 << 1;
    public static final int YAW_LEFT = 1 << 2;
    public static final int YAW_RIGHT = 1 << 3;
    public static final int ROLL_LEFT = 1 << 4;
    public static final int ROLL_RIGHT = 1 << 5;
    private static final int ALL_STEERING = PITCH_UP | PITCH_DOWN | YAW_LEFT | YAW_RIGHT | ROLL_LEFT | ROLL_RIGHT;
    private static final double TURN_RATE = Math.toRadians(45);

    public static final Type<PilotInput> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "pilot_input"));
    private static final StreamCodec<ByteBuf, PilotInput> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PilotInput::entityId,
            ByteBufCodecs.VAR_INT, PilotInput::steering,
            ByteBufCodecs.VAR_INT, PilotInput::throttleStep,
            ByteBufCodecs.BOOL, PilotInput::toggleEngine,
            PilotInput::new);

    @Override
    public Type<PilotInput> type() {
        return TYPE;
    }

    /** Server-thread entry point shared with the game tests. */
    public boolean handle(ServerPlayer player) {
        return (steering & ~ALL_STEERING) == 0 && throttleStep >= -1 && throttleStep <= 1
                && player.serverLevel().getEntity(entityId) instanceof CraftEntity craft
                && craft.acceptPilotInput(player, this);
    }

    Vec localAngularVelocity() {
        Vec axis = new Vec(axis(PITCH_DOWN, PITCH_UP), axis(YAW_LEFT, YAW_RIGHT), axis(ROLL_RIGHT, ROLL_LEFT));
        double length = axis.length();
        return length == 0 ? Vec.ZERO : axis.scale(TURN_RATE / length);
    }

    private int axis(int positive, int negative) {
        return Integer.signum(steering & positive) - Integer.signum(steering & negative);
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToServer(TYPE, CODEC, (input, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    input.handle(player);
                }
            });
        }

        private Registration() {}
    }
}
