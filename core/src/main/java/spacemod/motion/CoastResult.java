package spacemod.motion;

import java.util.Objects;
import spacemod.frames.AstroState;
import spacemod.orbit.FailureReason;

/** The state of a coast at a time, or why there is none. */
public sealed interface CoastResult {
    /** @param accuracyGuaranteed whether every propagation used reported it */
    record Success(AstroState state, boolean accuracyGuaranteed) implements CoastResult {
        public Success {
            Objects.requireNonNull(state, "state");
        }
    }

    record Failure(FailureReason reason, String message) implements CoastResult {
        public Failure {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(message, "message");
        }
    }
}
