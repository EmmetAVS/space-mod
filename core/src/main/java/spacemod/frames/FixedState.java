package spacemod.frames;

import spacemod.orbit.Vector3;

/** Position (m) and velocity (m/s) in a body-fixed frame. */
public record FixedState(Vector3 position, Vector3 velocity) {
    public FixedState {
        Checks.finite(position, "position");
        Checks.finite(velocity, "velocity");
    }
}
