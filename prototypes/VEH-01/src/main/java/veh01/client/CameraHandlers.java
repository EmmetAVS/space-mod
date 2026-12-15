package veh01.client;

import org.joml.Quaternionf;

import com.mojang.blaze3d.vertex.PoseStack;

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

    static void distance(CalculateDetachedCameraDistanceEvent event) {
        Entity viewer = Minecraft.getInstance().getCameraEntity();
        if (viewer != null && viewer.getVehicle() instanceof CraftEntity craft && craft.blocks() != null) {
            CraftBlocks blocks = craft.blocks();
            int longest = Math.max(blocks.sizeX(), Math.max(blocks.sizeY(), blocks.sizeZ()));
            event.setDistance((float) (CAMERA_DISTANCE_PER_SIDE * longest));
        }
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
