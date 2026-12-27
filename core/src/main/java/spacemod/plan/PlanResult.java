package spacemod.plan;

import java.util.Objects;

/** A plan, or why there is none. */
public sealed interface PlanResult {

    /** Catalog id of the central body. */
    String body();

    record Success(ManoeuvrePlan plan) implements PlanResult {
        public Success {
            Objects.requireNonNull(plan, "plan");
        }

        @Override
        public String body() {
            return plan.body();
        }
    }

    /**
     * @param body catalog id of the central body
     * @param reason why
     * @param node index in the list of the node that failed
     * @param message for people; its wording may change
     */
    record Failure(String body, PlanFailure reason, int node, String message)
            implements PlanResult {
        public Failure {
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(message, "message");
        }
    }
}
