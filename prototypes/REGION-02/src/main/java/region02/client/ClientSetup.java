package region02.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import region02.net.Payloads;
import spacemod.SpaceMod;

/** Connects the prototype's messages to the client classes. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {
    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        Payloads.onShift = ClientShift::apply;
        Payloads.onStep = SessionHud::show;
        Payloads.onRecord = message -> {
            if (message.start()) {
                RegionRecorder.start(message.label());
            } else {
                RegionRecorder.stop();
            }
        };
    }

    private ClientSetup() {}
}
