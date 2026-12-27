package spacemod.plan;

import java.util.List;
import java.util.Objects;
import spacemod.trajectory.PoweredTrajectory;

/**
 * The burns for a list of nodes and the path they give.
 *
 * @param craft the craft planned for
 * @param burns one for each node of at least 0.001 m/s, in order; copied
 * @param trajectory the craft's path from its state with exactly those burns
 */
public record ManoeuvrePlan(Craft craft, List<PlannedBurn> burns, PoweredTrajectory trajectory) {
    public ManoeuvrePlan {
        Objects.requireNonNull(craft, "craft");
        burns = List.copyOf(burns);
        Objects.requireNonNull(trajectory, "trajectory");
    }

    /** Catalog id of the central body. */
    public String body() {
        return craft.body();
    }
}
