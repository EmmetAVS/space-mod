package spacemod.frames;

import java.util.Objects;
import spacemod.orbit.StateVector;

/**
 * Position (m) and velocity (m/s) in the inertial frame centred on {@code body}, at universe time
 * {@code t} (microseconds).
 */
public record AstroState(String body, long t, StateVector state) {
    public AstroState {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(state, "state");
        Checks.finite(state.position(), "position");
        Checks.finite(state.velocity(), "velocity");
    }
}
