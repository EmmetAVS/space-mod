package region02.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.lwjgl.glfw.GLFW;
import spacemod.SpaceMod;

/** Hold C to look closer. A convenience of the test session, asked for by the requester. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class ClientZoom {
    private static final double FACTOR = 4;
    private static final KeyMapping ZOOM = new KeyMapping("key.region02.zoom", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C, "key.categories.region02");

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(ZOOM);
    }

    @SubscribeEvent
    static void fov(ViewportEvent.ComputeFov event) {
        if (ZOOM.isDown()) {
            event.setFOV(event.getFOV() / FACTOR);
        }
    }

    private ClientZoom() {}
}
