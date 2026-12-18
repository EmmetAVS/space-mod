package spacemod.client.craft;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import spacemod.SpaceMod;

/** Applies {@link RiderCulling} each client tick; the flag persists over the frames between ticks. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
final class RiderCullingClient {
    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            RiderCulling.update(minecraft.level.entitiesForRendering());
        }
    }

    private RiderCullingClient() {}
}
