package spacemod.target;

import java.util.List;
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

/** What a pilot's navigation computer lists, sent while its screen is open. */
public record ContactList(List<TargetUpdate.Content> contacts) implements CustomPacketPayload {
    public static final Type<ContactList> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "contacts"));
    static final StreamCodec<RegistryFriendlyByteBuf, ContactList> CODEC =
            TargetUpdate.Content.CODEC.apply(ByteBufCodecs.list()).map(ContactList::new, ContactList::contacts);

    /** Set by the client's own classes, so that registering here loads none of them on a server. */
    public static volatile Consumer<ContactList> onReceived = message -> {};

    @Override
    public Type<ContactList> type() {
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
