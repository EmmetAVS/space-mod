package spacemod.flight;

import java.util.Objects;
import spacemod.orbit.Vector3;

/**
 * A command to run the engine over the half-open interval of universe time {@code [start, end)}.
 *
 * @param start first instant of the burn, µs
 * @param end first instant after the burn, µs; {@code Long.MAX_VALUE} for an open-ended burn
 * @param throttle fraction of maximum thrust, in {@code (0, 1]}
 * @param direction unit thrust direction at {@code start}, in astronomical axes
 * @param angularVelocity constant rate at which the direction turns, rad/s in astronomical axes
 */
public record Burn(long start, long end, double throttle,
                   Vector3 direction, Vector3 angularVelocity) {
    /** How far {@code |direction|} may be from 1; an accepted direction is used normalised. */
    private static final double UNIT_TOLERANCE = 1e-9;

    public Burn {
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(angularVelocity, "angularVelocity");
        if (start >= end) {
            throw new IllegalArgumentException("start must be before end: " + start + ", " + end);
        }
        if (!(throttle > 0.0 && throttle <= 1.0)) {
            throw new IllegalArgumentException("throttle must be in (0, 1]: " + throttle);
        }
        if (!direction.isFinite()) {
            throw new IllegalArgumentException("direction must be finite: " + direction);
        }
        if (!angularVelocity.isFinite()) {
            throw new IllegalArgumentException(
                    "angularVelocity must be finite: " + angularVelocity);
        }
        if (!(Math.abs(direction.norm() - 1.0) <= UNIT_TOLERANCE)) {
            throw new IllegalArgumentException("direction must be a unit vector: " + direction);
        }
    }
}
