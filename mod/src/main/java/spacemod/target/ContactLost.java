package spacemod.target;

import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import spacemod.SpaceMod;

/**
 * Sent to a pilot once when a tracked contact is gone (UI-06 R2).
 *
 * @param channel 0 to 7, that it was on
 */
public record ContactLost(int channel, String name) implements CustomPacketPayload {
    public static final Type<ContactLost> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "contact_lost"));
    static final StreamCodec<RegistryFriendlyByteBuf, ContactLost> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ContactLost::channel, ByteBufCodecs.STRING_UTF8, ContactLost::name,
            ContactLost::new);

    /** Set by the client's own classes, so that registering here loads none of them on a server. */
    public static volatile Consumer<ContactLost> onReceived = message -> {};

    @Override
    public Type<ContactLost> type() {
        return TYPE;
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(TYPE, CODEC, (message, context) -> onReceived.accept(message));
        }

        private Registration() {}
    }
}
