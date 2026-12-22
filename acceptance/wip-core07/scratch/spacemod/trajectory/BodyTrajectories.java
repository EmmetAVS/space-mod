package spacemod.trajectory;
import java.util.*;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.*;
public final class BodyTrajectories {
    public static final String RAILS_MODEL = "spacemod:body-rails";
    public static final String CENTRE_MODEL = "spacemod:body-centre";
    private BodyTrajectories() {}
    private abstract static class Base implements Trajectory {
        @Override public long start() { return BodyCatalog.EPOCH_UT; }
        void check(long from, long to) { Check.at(from, 0); if (from > to) throw new IllegalArgumentException("x"); }
    }
    private static void known(BodyCatalog c, String body) {
        Objects.requireNonNull(c); Objects.requireNonNull(body);
        if (c.bodies().stream().noneMatch(b -> b.id().equals(body))) throw new IllegalArgumentException("unknown");
    }
    public static Trajectory of(BodyCatalog catalog, String body) {
        known(catalog, body);
        var b = catalog.body(body); String parent = b.parentId();
        if (parent == null) throw new IllegalArgumentException("root");
        double mu = catalog.body(parent).mu();
        return new Base() {
            @Override public Segment segment(long t) { Check.at(t, 0); return new Segment(0, Long.MAX_VALUE, parent, mu, RAILS_MODEL, true, Segment.Cause.ANCHOR); }
            @Override public TrajectoryResult at(long t) { Check.at(t, 0); return new TrajectoryResult.Success(new AstroState(parent, t, catalog.state(body, t)), OptionalDouble.empty(), true); }
            @Override public Optional<Bound> bound(long from, long to) {
                check(from, to);
                double a = b.orbit().semiMajorAxis(), e = b.orbit().eccentricity(), max = a * (1 + e) * (1 + 1e-9);
                return Optional.of(new Bound(a * (1 - e) * (1 - 1e-9), max, 0, 0x1p-41 * max));
            }
        };
    }
    public static Trajectory centreOf(BodyCatalog catalog, String body) {
        known(catalog, body);
        return new Base() {
            @Override public Segment segment(long t) { Check.at(t, 0); return new Segment(0, Long.MAX_VALUE, body, 0, CENTRE_MODEL, true, Segment.Cause.ANCHOR); }
            @Override public TrajectoryResult at(long t) { Check.at(t, 0); return new TrajectoryResult.Success(new AstroState(body, t, new StateVector(Vector3.ZERO, Vector3.ZERO)), OptionalDouble.empty(), true); }
            @Override public Optional<Bound> bound(long from, long to) { check(from, to); return Optional.of(new Bound(0, 0, 0, 0)); }
        };
    }
}
