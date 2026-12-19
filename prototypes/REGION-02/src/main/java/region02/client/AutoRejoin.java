package region02.client;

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
import spacemod.SpaceMod;

/**
 * In the session's clients, a lost connection is retried until the server is back: the restart steps
 * need the players to return without doing anything.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class AutoRejoin {
    private static final String ADDRESS = System.getProperty("region02.rejoin");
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
                || minecraft.screen instanceof TitleScreen) && ++wait >= 60) {
            wait = 0;
            ConnectScreen.startConnecting(new TitleScreen(), minecraft, ServerAddress.parseString(ADDRESS),
                    new ServerData("REGION-02 session", ADDRESS, ServerData.Type.OTHER), false, null);
        }
    }

    private AutoRejoin() {}
}
