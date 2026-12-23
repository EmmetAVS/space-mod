package spacemod.trajectory;
import java.util.*;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;
import spacemod.time.UniverseTime;
public final class KeplerCoast implements Trajectory {
    public static final long HOP_MICROS = 2_592_000_000_000L;
    public static final String MODEL = "spacemod:kepler-coast";
    private final AstroState anchor; private final boolean lost; private final double mu;
    private final List<Object[]> hops = new ArrayList<>();
    public KeplerCoast(BodyCatalog catalog, AstroState anchor, boolean accuracyLost) {
        Objects.requireNonNull(catalog); this.anchor = Objects.requireNonNull(anchor); lost = accuracyLost;
        mu = catalog.body(anchor.body()).mu();
        hops.add(new Object[] {anchor.state(), !lost, null});
    }
    public AstroState anchor() { return anchor; }
    @Override public long start() { return anchor.t(); }
    @Override public Segment segment(long t) {
        Check.at(t, start());
        long k = (t - start()) / HOP_MICROS; long s = start() + k * HOP_MICROS;
        long e = Long.MAX_VALUE - s <= HOP_MICROS ? Long.MAX_VALUE : s + HOP_MICROS;
        if (e != Long.MAX_VALUE && Long.MAX_VALUE - e < HOP_MICROS && t >= e) { s = e; e = Long.MAX_VALUE; }
        return new Segment(s, e, anchor.body(), mu, MODEL, true, k == 0 ? Segment.Cause.ANCHOR : Segment.Cause.REANCHOR);
    }
    private synchronized Object[] hop(int k) {
        while (hops.size() <= k) {
            Object[] last = hops.get(hops.size() - 1);
            if (last[2] != null) { hops.add(last); continue; }
            long base = anchor.t() + (hops.size() - 1) * HOP_MICROS;
            var r = HopCoast.stateAt(new AstroState(anchor.body(), base, (StateVector) last[0]), mu, base + HOP_MICROS);
            if (r instanceof CoastResult.Success s) hops.add(new Object[] {s.state().state(), (Boolean) last[1] && s.accuracyGuaranteed(), null});
            else hops.add(new Object[] {null, false, ((CoastResult.Failure) r).reason().name()});
        }
        return hops.get(k);
    }
    @Override public TrajectoryResult at(long t) {
        Check.at(t, start());
        long elapsed = t - start();
        long k = elapsed <= 0 ? 0 : (elapsed - 1) / HOP_MICROS;
        if (elapsed < 0 || elapsed > (1L << 20) * HOP_MICROS) return new TrajectoryResult.Failure("too far from the anchor");
        Object[] h = hop((int) k);
        if (h[2] != null) return new TrajectoryResult.Failure((String) h[2]);
        long base = start() + k * HOP_MICROS;
        var r = HopCoast.stateAt(new AstroState(anchor.body(), base, (StateVector) h[0]), mu, t);
        if (r instanceof CoastResult.Success s) return new TrajectoryResult.Success(s.state(), OptionalDouble.empty(), (Boolean) h[1] && s.accuracyGuaranteed());
        return new TrajectoryResult.Failure(((CoastResult.Failure) r).reason().name());
    }
    @Override public Optional<Bound> bound(long from, long to) {
        Check.at(from, start());
        if (from > to || to > segment(from).end()) throw new IllegalArgumentException("bound");
        if (!(at(from) instanceof TrajectoryResult.Success a) || !(at(to) instanceof TrajectoryResult.Success b)) return Optional.empty();
        var s = a.state().state();
        var r = new KeplerPropagator().propagate(s, mu, UniverseTime.secondsBetween(from, to));
        double min;
        if (to == from) min = s.position().norm();
        else if (r instanceof PropagationResult.Success ok) min = ok.diagnostics().minimumDistanceInSpan();
        else return Optional.empty();
        min = Math.min(min, Math.min(s.position().norm(), b.state().state().position().norm()));
        double r0 = s.position().norm(); double v2 = s.velocity().dot(s.velocity());
        double alpha = 2 / r0 - v2 / mu;
        double max = Math.max(r0, b.state().state().position().norm());
        if (alpha > 0) {
            double e = s.position().scale(v2 - mu / r0).minus(s.velocity().scale(s.position().dot(s.velocity()))).norm() / mu;
            max = Math.max(max, (1 + e) / alpha);
        }
        min *= 1 - 1e-9; max *= 1 + 1e-9;
        if (!(min > 0)) return Optional.empty();
        return Optional.of(new Bound(min, max, 0, 0x1p-41 * max));
    }
}
