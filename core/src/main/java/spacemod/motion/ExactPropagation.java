package spacemod.motion;

import java.util.Objects;
import spacemod.orbit.MicrosecondPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;

/** Two-body propagation by an integer number of microseconds, keeping every one (CORE-11 R2). */
public final class ExactPropagation {
    private ExactPropagation() {}

    /**
     * The state after the exact duration of {@code micros} (positive, zero or negative), with
     * {@code KeplerPropagator}'s default settings. Success or failure, reason and diagnostics are
     * the propagator's for that duration as a {@code double}.
     */
    public static PropagationResult propagate(StateVector state, double mu, long micros) {
        Objects.requireNonNull(state, "state");
        return MicrosecondPropagation.propagate(state, mu, micros);
    }
}
