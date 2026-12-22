package spacemod.events;
import java.util.*;
import spacemod.bodies.BodyCatalog;
import spacemod.trajectory.*;
public record Subject(String id, Trajectory trajectory, long revision) {
    public Subject { Objects.requireNonNull(id); Objects.requireNonNull(trajectory); }
    public static Subject object(UUID id, Trajectory trajectory) { return new Subject(id.toString(), trajectory, 0); }
    public static Subject body(BodyCatalog catalog, String body) { return new Subject(body, BodyTrajectories.centreOf(catalog, body), 0); }
}
