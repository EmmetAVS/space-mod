package spacemod.orbit;

import java.util.Objects;

/**
 * The outcome of {@link KeplerPropagator#propagate}: either a {@link Success} carrying the final
 * state, or a {@link Failure} carrying a reason and no state at all, so an invalid state can never
 * be read by accident.
 */
public sealed interface PropagationResult {

    Diagnostics diagnostics();

    /**
     * @param state the final state
     * @param elapsedTime the simulated time (s); equal to the requested duration, sign included
     */
    record Success(StateVector state, double elapsedTime, Diagnostics diagnostics)
            implements PropagationResult {
        public Success {
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(diagnostics, "diagnostics");
        }
    }

    record Failure(FailureReason reason, String message, Diagnostics diagnostics)
            implements PropagationResult {
        public Failure {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(message, "message");
            Objects.requireNonNull(diagnostics, "diagnostics");
        }
    }
}
