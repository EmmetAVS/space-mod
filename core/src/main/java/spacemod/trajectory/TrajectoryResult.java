package spacemod.trajectory;

import java.util.Objects;
import java.util.OptionalDouble;
import spacemod.frames.AstroState;

/** The outcome of {@link Trajectory#at}: a state, or the reason why there is none. */
public sealed interface TrajectoryResult {

    /**
     * @param state the state, about the central body of the segment the instant falls in
     * @param propellant propellant in kg, present only if the model tracks it
     * @param accuracyGuaranteed whether the provider's accuracy guarantee holds here; once false it
     *     is false at every later instant (CORE-07 P4)
     */
    record Success(AstroState state, OptionalDouble propellant, boolean accuracyGuaranteed)
            implements TrajectoryResult {
        public Success {
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(propellant, "propellant");
        }
    }

    /** No state; once an instant fails every later instant fails (CORE-07 P4). */
    record Failure(String reason) implements TrajectoryResult {
        public Failure {
            Objects.requireNonNull(reason, "reason");
            if (reason.isEmpty()) {
                throw new IllegalArgumentException("a failure needs a reason");
            }
        }
    }
}
