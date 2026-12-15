package spacemod.frames;

import spacemod.orbit.Vector3;

/** Ship-local position (m) and velocity relative to the craft (m/s). */
public record ShipState(Vector3 position, Vector3 velocity) {
    public ShipState {
        Checks.finite(position, "position");
        Checks.finite(velocity, "velocity");
    }
}
