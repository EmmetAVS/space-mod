package spacemod.universe;

import java.util.Objects;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import world01.math.Rule.Side;

/**
 * WORLD-01: where a craft is, whole.
 *
 * @param velocity on the surface, metres per second relative to the ground, which with the pose is the craft's true
 *     state; zero in space, where the orbit is
 * @param region the region the craft is drawn in; null on the surface, and for craft placed by the product's
 *     commands, which stay where they are put
 */
public record Place(Side side, Vec position, Quat rotation, Vec velocity, CoastingOrbit orbit, Region region) {
    static final Place NEW = new Place(Side.SPACE, Vec.ZERO, Quat.IDENTITY, Vec.ZERO, null, null);

    /** A part of the space dimension: block {@code anchor} stands for the coasting point {@code origin}. */
    public record Region(Vec anchor, CoastingOrbit origin) {}

    public Place {
        Objects.requireNonNull(side);
        if (side == Side.SURFACE && (orbit != null || region != null)) {
            throw new IllegalArgumentException("a craft on the surface has no orbit");
        }
    }

    public static Place surface(Vec position, Quat rotation, Vec velocity) {
        return new Place(Side.SURFACE, position, rotation, velocity, null, null);
    }

    public static Place space(Vec position, Quat rotation, CoastingOrbit orbit, Region region) {
        return new Place(Side.SPACE, position, rotation, Vec.ZERO, orbit, region);
    }

    /** Whether {@code world01.server.Flight} moves the craft, not its entity. */
    public boolean flown() {
        return side == Side.SURFACE || region != null;
    }

    Place withPose(Vec newPosition, Quat newRotation) {
        return new Place(side, newPosition, newRotation, velocity, orbit, region);
    }

    Place withOrbit(CoastingOrbit newOrbit) {
        return new Place(side, position, rotation, velocity, newOrbit, region);
    }

    // NBT writes -0.0 as 0.0, and a restart must give the same doubles back. Adding 0.0 does that now.
    Place unsigned() {
        return new Place(side, new Vec(position.x() + 0.0, position.y() + 0.0, position.z() + 0.0),
                new Quat(rotation.x() + 0.0, rotation.y() + 0.0, rotation.z() + 0.0, rotation.w() + 0.0),
                new Vec(velocity.x() + 0.0, velocity.y() + 0.0, velocity.z() + 0.0), orbit, region);
    }
}
