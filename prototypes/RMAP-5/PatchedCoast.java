import java.util.*;
import spacemod.bodies.*;
import spacemod.events.*;
import spacemod.frames.*;
import spacemod.trajectory.*;

/**
 * Patched conics as a CORE-04 trajectory: Kepler arcs joined where the distance to a body crosses
 * its sphere of influence. Hand-offs are found with the product's EventSearch when built, up to a
 * horizon; beyond the horizon at() fails, which is CORE-04's PREDICTION_END.
 */
final class PatchedCoast implements Trajectory {
    static final double LEAVE = 1.01; // leaving radius over entering radius
    record Arc(KeplerCoast coast, long start, long end) {}
    final List<Arc> arcs = new ArrayList<>();
    final long horizon;
    long evaluations;

    /** Laplace's radius a (m/M)^(2/5): one constant per body. */
    static double soi(BodyCatalog c, String id) {
        Body b = c.body(id);
        return b.orbit().semiMajorAxis() * Math.pow(b.mu() / c.body(b.parentId()).mu(), 0.4);
    }

    PatchedCoast(BodyCatalog cat, AstroState anchor, long horizon, double leave) {
        this.horizon = horizon;
        BodyTree tree = BodyTree.of(cat);
        EventSearch search = new EventSearch(cat);
        AstroState a = anchor;
        for (int n = 0; ; n++) {
            KeplerCoast k = new KeplerCoast(cat, a, false);
            Subject s = Subject.object(new UUID(0, 1), k);
            long best = Long.MAX_VALUE;
            String to = null;
            Body here = cat.body(a.body());
            for (Body b : cat.bodies()) {
                boolean child = here.id().equals(b.parentId());
                boolean self = b == here && b.parentId() != null;
                if (!child && !self) continue;
                double d = soi(cat, b.id()) * (self ? leave : 1);
                var c = search.crossings(s, Subject.body(cat, b.id()), d, a.t(), Math.min(horizon, best));
                evaluations += c.evaluations();
                if (c.end() != EventSearch.End.COMPLETE) throw new IllegalStateException("search: " + c);
                if (!c.instants().isEmpty() && c.instants().get(0) < best) {
                    best = c.instants().get(0);
                    to = self ? b.parentId() : b.id();
                }
            }
            arcs.add(new Arc(k, a.t(), best));
            if (to == null || n > 60) return;
            a = BodyFrames.convert(tree, ((TrajectoryResult.Success) k.at(best)).state(), to);
        }
    }
    Arc arc(long t) {
        for (Arc a : arcs) if (t < a.end) return a;
        throw new IllegalStateException();
    }
    public long start() { return arcs.get(0).start; }
    public Segment segment(long t) {
        Arc a = arc(t);
        Segment s = a.coast.segment(t);
        boolean first = s.start() == a.start && a != arcs.get(0);
        return new Segment(s.start(), Math.min(s.end(), a.end), s.body(), s.mu(), s.model(), true,
                first ? Segment.Cause.MODEL_CHANGE : s.cause());
    }
    public TrajectoryResult at(long t) {
        return t > horizon ? new TrajectoryResult.Failure("beyond the horizon") : arc(t).coast.at(t);
    }
    public Optional<Bound> bound(long f, long t) { return arc(f).coast.bound(f, t); }
}
