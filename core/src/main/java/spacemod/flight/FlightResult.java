package spacemod.flight;

import java.util.Objects;

/** The outcome of {@link FlightPath#at}: a state, or the reason why none can be given. */
public sealed interface FlightResult {

    /**
     * @param state the craft at the requested time
     * @param thrusting whether a burn covers the time and propellant remains
     * @param accuracyGuaranteed whether every interval from the anchor to the time is inside the
     *     supported operating range
     */
    record Success(FlightState state, boolean thrusting, boolean accuracyGuaranteed)
            implements FlightResult {
        public Success {
            Objects.requireNonNull(state, "state");
        }
    }

    record Failure(FlightFailure reason, String message) implements FlightResult {
        public Failure {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(message, "message");
        }
    }
}
