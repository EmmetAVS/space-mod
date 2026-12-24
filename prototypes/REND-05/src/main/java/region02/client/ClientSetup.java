// REND-05 prototype copy of prototypes/REGION-02/src/main/java/region02/client/ClientSetup.java: it connects
// REND-05's messages too, and its session panel in place of REGION-02's. Nothing records REGION-02's own log.
package region02.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import region02.net.Payloads;
import rend05.client.ClientCraft;
import rend05.client.SessionHud;
import rend05.net.Messages;
import spacemod.SpaceMod;

/** Connects the prototypes' messages to the client classes. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {
    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        Payloads.onShift = ClientShift::apply;
        Payloads.onStep = SessionHud::show;
        Messages.onStates = ClientCraft::states;
        Messages.onFrame = ClientCraft::frame;
        Messages.onControl = ClientCraft::control;
    }

    private ClientSetup() {}
}
