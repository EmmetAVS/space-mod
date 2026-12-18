package spacemod.client.craft;

import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.slf4j.Logger;
import spacemod.craft.CraftEntity;
import spacemod.SpaceMod;

/**
 * TEMPORARY (VEH-04 R1): logs why a seated rider's model is or is not drawn. It changes nothing
 * that is drawn or culled. Remove before the candidate.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
final class RiderCullingProbe {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Set<Integer> DRAWN = new HashSet<>();

    @SubscribeEvent
    static void drawn(RenderLivingEvent.Pre<?, ?> event) {
        DRAWN.add(event.getEntity().getId());
    }

    @SubscribeEvent
    static void frame(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            DRAWN.clear(); // before entities, so that models drawn by screens do not count
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = event.getCamera();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || minecraft.level == null
                || !camera.isDetached()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = camera.getPosition();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (!(entity instanceof CraftEntity craft)) {
                continue;
            }
            double speed = 20 * craft.position().distanceTo(new Vec3(craft.xo, craft.yo, craft.zo));
            if (speed < 50) {
                continue;
            }
            for (Entity rider : craft.getPassengers()) {
                if (!(rider instanceof LivingEntity)) {
                    continue;
                }
                AABB current = rider.getBoundingBoxForCulling();
                AABB drawnBox = current.move(rider.getPosition(partial).subtract(rider.position()));
                LOG.info(String.format(Locale.ROOT,
                        "VEH04 view=%s speed=%.0f rider=%d partial=%.3f drawn=%b gameTest=%b "
                                + "currentInFrustum=%b drawnInFrustum=%b sectionCompiled=%b "
                                + "current=%s drawnAt=%s eye=%s",
                        minecraft.options.getCameraType(),
                        speed,
                        rider.getId(),
                        partial,
                        DRAWN.contains(rider.getId()),
                        minecraft.getEntityRenderDispatcher()
                                .shouldRender(rider, event.getFrustum(), eye.x, eye.y, eye.z),
                        event.getFrustum().isVisible(current.inflate(0.5)),
                        event.getFrustum().isVisible(drawnBox.inflate(0.5)),
                        minecraft.levelRenderer.isSectionCompiled(rider.blockPosition()),
                        current.getCenter(),
                        drawnBox.getCenter(),
                        eye));
            }
        }
    }

    private RiderCullingProbe() {}
}
