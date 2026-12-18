package region01.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import region01.net.Payloads;
import spacemod.craft.CraftEntity;

/**
 * The client's part of a recentring. A floating player's change of velocity is added here, where
 * their motion is computed. For the coordinated jump, the craft and the other players are moved in
 * one go, positions, previous positions and blend targets alike, so that the next frame draws the
 * whole region shifted and nothing is blended. The local floating player is moved by the server's
 * relative teleport, which arrives with this message.
 */
final class ClientShift {
    static void apply(Payloads.Shift message) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return;
        }
        if (!(player.getVehicle() instanceof CraftEntity)) {
            player.setDeltaMovement(player.getDeltaMovement().add(message.vx(), message.vy(), message.vz()));
        }
        RegionRecorder.event("recentre", "coordinated=" + message.world() + ";shift=" + message.sx() + " "
                + message.sy() + " " + message.sz());
        if (!message.world()) {
            return;
        }
        Vec3 shift = new Vec3(message.sx(), message.sy(), message.sz());
        for (int id : message.craft()) {
            if (level.getEntity(id) instanceof CraftEntity craft) {
                craft.shiftClientState(shift);
                // Riders are placed from their craft each tick; their previous positions must move too.
                for (Entity rider : craft.getPassengers()) {
                    move(rider, shift);
                }
            }
        }
        for (int id : message.players()) {
            Entity other = level.getEntity(id);
            if (other != null && other != player) {
                double x = other.lerpTargetX() + shift.x;
                double y = other.lerpTargetY() + shift.y;
                double z = other.lerpTargetZ() + shift.z;
                float yRot = other.lerpTargetYRot();
                float xRot = other.lerpTargetXRot();
                move(other, shift);
                // Any blend under way was towards a place before the shift.
                other.lerpTo(x, y, z, yRot, xRot, 3);
            }
        }
    }

    private static void move(Entity entity, Vec3 shift) {
        entity.setPos(entity.position().add(shift));
        entity.xo += shift.x;
        entity.yo += shift.y;
        entity.zo += shift.z;
        entity.xOld += shift.x;
        entity.yOld += shift.y;
        entity.zOld += shift.z;
    }

    private ClientShift() {}
}
