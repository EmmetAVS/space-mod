package spacemod.frames;

import spacemod.orbit.Vector3;

/** Position (blocks) and velocity (blocks per second) in the native axes of the space dimension. */
public record NativeState(Vector3 position, Vector3 velocity) {
    public NativeState {
        Checks.finite(position, "position");
        Checks.finite(velocity, "velocity");
    }
}
