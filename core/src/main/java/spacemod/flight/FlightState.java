package spacemod.flight;

import java.util.Objects;
import spacemod.orbit.StateVector;

/**
 * A craft at one instant.
 *
 * @param time universe time, µs
 * @param state position (m) and velocity (m/s) in the central body's inertial frame
 * @param propellant remaining propellant, kg
 */
public record FlightState(long time, StateVector state, double propellant) {
    public FlightState {
        Objects.requireNonNull(state, "state");
        if (time < 0) {
            throw new IllegalArgumentException("time must be >= 0: " + time);
        }
        if (!state.position().isFinite()) {
            throw new IllegalArgumentException("position must be finite: " + state.position());
        }
        if (!state.velocity().isFinite()) {
            throw new IllegalArgumentException("velocity must be finite: " + state.velocity());
        }
        if (!(propellant >= 0.0 && propellant < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("propellant must be finite and >= 0: " + propellant);
        }
    }
}
