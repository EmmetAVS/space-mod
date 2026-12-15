package veh01.client;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import veh01.CraftBlocks;
import veh01.CraftEntity;
import veh01.CraftPose;

/** The cockpit view, the exterior camera and the tilt of other riders' models. */
final class CameraHandlers {
    private static final double CAMERA_DISTANCE_PER_SIDE = 1.5;

    private CameraHandlers() {}

    /** While seated, the player's look is relative to the craft; turn it into world angles. */
    static void angles(ViewportEvent.ComputeCameraAngles event) {
        Entity viewer = event.getCamera().getEntity();
        if (viewer == null || !(viewer.getVehicle() instanceof CraftEntity craft) || craft.blocks() == null) {
            return;
        }
        float[] angles = CraftPose.cameraAngles(craft.rotation((float) event.getPartialTick()),
                event.getYaw(), event.getPitch());
        event.setYaw(angles[0]);
        event.setPitch(angles[1]);
        event.setRoll(angles[2]);
    }

    private static double exteriorDistance(CraftBlocks blocks) {
        int longest = Math.max(blocks.sizeX(), Math.max(blocks.sizeY(), blocks.sizeZ()));
        return CAMERA_DISTANCE_PER_SIDE * longest;
    }

    static void distance(CalculateDetachedCameraDistanceEvent event) {
        Entity viewer = Minecraft.getInstance().getCameraEntity();
        if (viewer != null && viewer.getVehicle() instanceof CraftEntity craft && craft.blocks() != null) {
            event.setDistance((float) exteriorDistance(craft.blocks()));
        }
    }

    /**
     * The exterior camera orbits the craft's centre, not the seat. The game places the camera on the
     * viewer's eyes and then steps back, so the camera is moved here. This event is the first one after
     * {@code Camera.setup} and before the frustum is built from the camera position; setting the
     * position again every frame from the craft is harmless. The step back is not clipped by blocks.
     */
    static void centreExterior(ViewportEvent.ComputeFov event) {
        Camera camera = event.getCamera();
        if (!camera.isDetached() || !(camera.getEntity().getVehicle() instanceof CraftEntity craft)
                || craft.blocks() == null) {
            return;
        }
        Vector3f look = camera.getLookVector();
        Vector3d at = CraftPose.exteriorCamera(craft.pose((float) event.getPartialTick()).position(),
                look.x(), look.y(), look.z(), exteriorDistance(craft.blocks()));
        camera.setPosition(at.x(), at.y(), at.z());
    }

    /** Turns a seated model with its craft, about the eyes. */
    static void tiltRider(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity rider = event.getEntity();
        if (rider.getVehicle() instanceof CraftEntity craft) {
            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(0, rider.getEyeHeight(), 0);
            pose.mulPose(new Quaternionf(craft.rotation(event.getPartialTick())));
            pose.translate(0, -rider.getEyeHeight(), 0);
        }
    }

    static void restoreRider(RenderLivingEvent.Post<?, ?> event) {
        if (event.getEntity().getVehicle() instanceof CraftEntity) {
            event.getPoseStack().popPose();
        }
    }
}
