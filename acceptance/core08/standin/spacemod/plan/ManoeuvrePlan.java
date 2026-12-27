package spacemod.plan;

import java.util.List;
import java.util.Objects;
import spacemod.trajectory.PoweredTrajectory;

public record ManoeuvrePlan(Craft craft, List<PlannedBurn> burns, PoweredTrajectory trajectory) {
    public ManoeuvrePlan {
        Objects.requireNonNull(craft, "craft");
        burns = List.copyOf(burns);
        Objects.requireNonNull(trajectory, "trajectory");
    }

    public String body() {
        return craft.body();
    }
}
