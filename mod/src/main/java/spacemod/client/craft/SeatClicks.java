package spacemod.client.craft;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import spacemod.SpaceMod;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.SeatRequest;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.SeatRay;
import spacemod.craft.math.Vec;

/** Turns a right click on a craft's seat into a {@link SeatRequest}. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SeatClicks {
    private static final double REACH = 4.5;

    @SubscribeEvent
    static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (!event.isUseItem() || player == null || level == null || player.isSpectator()) {
            return;
        }

        // A seated player's yaw and pitch are relative to their craft, so vanilla's own crosshair
        // target is wrong for them; build the ray in the world.
        Vec origin;
        Vec direction = Vec.look(player.getYRot(), player.getXRot());
        CraftEntity own = player.getVehicle() instanceof CraftEntity craft && craft.seatOf(player) >= 0
                ? craft : null;
        if (own != null) {
            CraftPose pose = own.pose(1);
            origin = pose.toWorld(CraftDesign.eye(own.seatOf(player)));
            direction = pose.rotation().apply(direction);
        } else {
            Vec3 eyes = player.getEyePosition();
            origin = new Vec(eyes.x, eyes.y, eyes.z);
        }

        CraftEntity target = null;
        SeatRay.Hit nearest = null;
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof CraftEntity craft)) {
                continue;
            }
            int skip = craft == own ? craft.seatOf(player) : -1;
            SeatRay.Hit hit = SeatRay.nearest(origin, direction, REACH, craft.pose(1), seat -> seat != skip)
                    .orElse(null);
            if (hit != null && (nearest == null || hit.distance() < nearest.distance())) {
                target = craft;
                nearest = hit;
            }
        }
        if (nearest == null || target.occupant(nearest.seat()) != null
                || obstructed(level, player, origin, direction, nearest.distance())) {
            return;
        }

        event.setCanceled(true);
        event.setSwingHand(false);
        // The event fires once per hand; one request is enough.
        if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {
            PacketDistributor.sendToServer(new SeatRequest(target.getId(), nearest.seat()));
            player.swing(event.getHand());
        }
    }

    /** Whether a block or an entity is in the way. Players seated in craft do not count: they fill their seats. */
    private static boolean obstructed(ClientLevel level, LocalPlayer player, Vec origin, Vec direction, double distance) {
        Vec3 from = new Vec3(origin.x(), origin.y(), origin.z());
        Vec3 to = from.add(direction.x() * distance, direction.y() * distance, direction.z() * distance);
        HitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            return true;
        }
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, from, to, new AABB(from, to).inflate(1),
                e -> !e.isSpectator() && e.isPickable() && !(e.getVehicle() instanceof CraftEntity),
                distance * distance);
        return entity != null;
    }

    private SeatClicks() {}
}
