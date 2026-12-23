package spacemod.events;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import spacemod.bodies.BodyCatalog;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.Trajectory;

/**
 * Something that takes part in a search: a trajectory with an identity and a record revision.
 *
 * @param id the object's lower-case UUID text, or a body's id
 * @param revision the revision of the record the trajectory belongs to (0 for bodies)
 */
public record Subject(String id, Trajectory trajectory, long revision) {
    public Subject {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(trajectory, "trajectory");
    }

    /** An object, at revision 0. */
    public static Subject object(UUID id, Trajectory trajectory) {
        Objects.requireNonNull(id, "id");
        return new Subject(id.toString().toLowerCase(Locale.ROOT), trajectory, 0);
    }

    /**
     * A body's centre.
     *
     * @throws IllegalArgumentException if the catalog has no such body
     */
    public static Subject body(BodyCatalog catalog, String body) {
        return new Subject(body, BodyTrajectories.centreOf(catalog, body), 0);
    }

    /** Whether this is a body's centre rather than an object. */
    boolean isBody() {
        return trajectory.segment(trajectory.start()).model()
                .equals(BodyTrajectories.CENTRE_MODEL);
    }
}
