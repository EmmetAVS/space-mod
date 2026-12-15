package spacemod.orbit;

import java.util.Objects;

/**
 * A position (m) and velocity (m/s) in the central body's inertial frame, with the body at the
 * origin.
 */
public record StateVector(Vector3 position, Vector3 velocity) {
    public StateVector {
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(velocity, "velocity");
    }
}
