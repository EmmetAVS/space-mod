package assy01.client;

import assy01.Assy01;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** A lost connection is retried until the server is back, as in REGION-02: the session restarts it. */
@EventBusSubscriber(modid = Assy01.MOD_ID, value = Dist.CLIENT)
public final class AutoRejoin {
    private static final String ADDRESS = System.getProperty("assy01.rejoin");
    private static boolean joined;
    private static int wait;

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (ADDRESS == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            joined = true;
            wait = 0;
        } else if (joined && (minecraft.screen instanceof DisconnectedScreen
                || minecraft.screen instanceof TitleScreen) && ++wait >= 100) {
            wait = 0;
            ConnectScreen.startConnecting(new TitleScreen(), minecraft, ServerAddress.parseString(ADDRESS),
                    new ServerData("ASSY-01 session", ADDRESS, ServerData.Type.OTHER), false, null);
        }
    }

    private AutoRejoin() {}
}
