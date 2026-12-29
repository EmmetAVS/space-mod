package spacemod.region;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;

/**
 * A connected player floating in a region (REGION-04 R5). Their client computes their motion, so
 * their velocity here is what their packets last showed.
 */
final class Floater {
    /** A client sends nothing when it does not move, but may be late by some ticks. */
    private static final int QUIET_TICKS = 5;

    ServerPlayer player;
    Region region;
    /** The state in the tick before, for when the region's origin has none any more. */
    AstroState state;
    /** In Minecraft, m/s. */
    private Vector3 velocity = Vector3.ZERO;
    /** The movement last looked at. Minecraft makes a new object for each packet. */
    private Vec3 seen;
    private int quiet;
    /** The first movement after a teleport only repeats the teleport. */
    private boolean echo;

    Floater(ServerPlayer player, Region region) {
        this.player = player;
        this.region = region;
        this.seen = player.getKnownMovement();
    }

    Vector3 position() {
        return Coordinates.vector(player.position());
    }

    Vector3 velocity() {
        return velocity;
    }

    void setVelocity(Vector3 newVelocity) {
        velocity = newVelocity;
    }

    /** The state in {@code frame}, which is the region's. */
    AstroState state(RegionFrame frame) {
        return frame.toAstro(new NativeState(position(), velocity));
    }

    /** After a transfer: nothing their client has sent so far says anything about this. */
    void arrived(Region newRegion, Vector3 newVelocity) {
        region = newRegion;
        velocity = newVelocity;
        seen = player.getKnownMovement();
        quiet = 0;
        echo = true;
    }

    /** Once a tick. */
    void look() {
        findVelocity();
        // Minecraft sends a player its own idea of their velocity when something hurts or pushes
        // them, and knows nothing of how they move otherwise.
        player.setDeltaMovement(Transfer.perTick(velocity));
    }

    private void findVelocity() {
        Entity vehicle = player.getRootVehicle();
        if (vehicle != player && !(vehicle.getControllingPassenger() instanceof ServerPlayer)) {
            velocity = Coordinates.vector(vehicle.getDeltaMovement()).scale(20);
            return;
        }
        if (player.connection.awaitingPositionFromClient != null) {
            return;
        }
        Vec3 movement = (vehicle == player ? player : vehicle).getKnownMovement();
        if (movement == seen) {
            if (++quiet > QUIET_TICKS) {
                velocity = Vector3.ZERO;
            }
            return;
        }
        seen = movement;
        quiet = 0;
        if (echo) {
            echo = false;
        } else {
            velocity = Coordinates.vector(movement).scale(20);
        }
    }
}
