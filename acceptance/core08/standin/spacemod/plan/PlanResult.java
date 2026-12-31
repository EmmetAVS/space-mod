package spacemod.plan;

import java.util.Objects;

public sealed interface PlanResult {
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

    record Failure(String body, PlanFailure reason, int node, String message) implements PlanResult {
        public Failure {
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(message, "message");
        }
    }
}
