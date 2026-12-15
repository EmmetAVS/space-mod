package spacemod.client.craft;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import spacemod.SpaceMod;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CameraAngles;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/** The cockpit view, the exterior camera and the tilt of seated players' models. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class CraftCameras {
    /** How far out the exterior camera sits, in multiples of the craft's longest side. */
    private static final double EXTERIOR_DISTANCE =
            1.5 * Math.max(CraftDesign.WIDTH, Math.max(CraftDesign.HEIGHT, CraftDesign.LENGTH));

    /**
     * While seated, the player's look is relative to the craft; turn it into world angles. The game
     * mirrors these afterwards for the front-facing third-person view.
     */
    @SubscribeEvent
    static void angles(ViewportEvent.ComputeCameraAngles event) {
        Entity viewer = event.getCamera().getEntity();
        if (viewer == null || !(viewer.getVehicle() instanceof CraftEntity craft)) {
            return;
        }
        CameraAngles angles = CameraAngles.of(
                craft.pose((float) event.getPartialTick()).rotation(), event.getYaw(), event.getPitch());
        event.setYaw(angles.yaw());
        event.setPitch(angles.pitch());
        event.setRoll(angles.roll());
    }

    @SubscribeEvent
    static void distance(CalculateDetachedCameraDistanceEvent event) {
        Entity viewer = Minecraft.getInstance().getCameraEntity();
        if (viewer != null && viewer.getVehicle() instanceof CraftEntity) {
            event.setDistance((float) EXTERIOR_DISTANCE);
        }
    }

    /**
     * Places the camera from the craft's pose: at the seat's eye point in first person, and behind
     * the craft's centre along the look direction in third person. The game would place it from the
     * player's own interpolated position, which follows a turning craft along a chord.
     *
     * <p>This event is the first one after {@code Camera.setup} and before the frustum is built.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void position(ViewportEvent.ComputeFov event) {
        Camera camera = event.getCamera();
        Entity viewer = camera.getEntity();
        if (viewer == null || !(viewer.getVehicle() instanceof CraftEntity craft)) {
            return;
        }
        int seat = craft.seatOf(viewer);
        if (seat < 0) {
            return;
        }
        CraftPose pose = craft.pose((float) camera.getPartialTickTime());
        Vec at;
        if (camera.isDetached()) {
            Vector3f look = camera.getLookVector();
            at = pose.position().add(new Vec(look.x(), look.y(), look.z()).scale(-EXTERIOR_DISTANCE));
        } else {
            at = pose.toWorld(CraftDesign.eye(seat));
        }
        camera.setPosition(at.x(), at.y(), at.z());
    }

    /** Turns a seated model with its craft, about the eyes. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tiltRider(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity rider = event.getEntity();
        if (rider.getVehicle() instanceof CraftEntity craft) {
            Quat q = craft.pose(event.getPartialTick()).rotation();
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(0, rider.getEyeHeight(), 0);
            pose.mulPose(new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()));
            pose.translate(0, -rider.getEyeHeight(), 0);
        }
    }

    @SubscribeEvent
    static void restoreRider(RenderLivingEvent.Post<?, ?> event) {
        if (event.getEntity().getVehicle() instanceof CraftEntity) {
            event.getPoseStack().popPose();
        }
    }

    private CraftCameras() {}
}
