package spacemod.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import spacemod.SpaceMod;
import spacemod.sky.SkyScene;

/**
 * The scene the sky is drawn from. A single value the renderer reads each frame; FLY-01 will
 * supply real positions through it. The debug command changes it for this client only; it is
 * not saved and returns to the default when the player leaves the world (R7).
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SkyState {
    private static volatile SkyScene scene = SkyScene.defaultScene();

    public static SkyScene scene() {
        return scene;
    }

    public static void set(SkyScene newScene) {
        scene = newScene;
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        scene = SkyScene.defaultScene();
    }

    private SkyState() {}
}
