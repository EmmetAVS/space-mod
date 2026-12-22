package spacemod.trajectory;
import java.util.*;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.*;
import spacemod.frames.AstroState;
public final class PoweredTrajectory implements Trajectory {
    public static final String MODEL = "spacemod:powered-flight";
    private final String body; private final double mu; private final Propulsion propulsion;
    private final long start; private final List<Burn> burns; private final boolean lost; private final FlightPath path;
    private final long[] cuts; private final List<Segment.Cause> causes = new ArrayList<>();
    public PoweredTrajectory(BodyCatalog catalog, String body, Propulsion propulsion, FlightState anchor, List<Burn> burns, boolean accuracyLost) {
        Objects.requireNonNull(catalog); this.body = Objects.requireNonNull(body); this.propulsion = Objects.requireNonNull(propulsion);
        Objects.requireNonNull(anchor); this.burns = List.copyOf(burns); lost = accuracyLost; start = anchor.time();
        mu = catalog.body(body).mu(); path = new FlightPath(mu, propulsion, anchor, this.burns);
        OptionalLong out = path.propellantExhaustedAt();
        long x = out.isPresent() ? out.getAsLong() : Long.MAX_VALUE;
        List<long[]> runs = new ArrayList<>();
        for (Burn b : this.burns) {
            if (b.start() >= x) continue;
            long end = Math.min(b.end(), x);
            if (!runs.isEmpty() && runs.get(runs.size() - 1)[1] == b.start()) runs.get(runs.size() - 1)[1] = end;
            else runs.add(new long[] {b.start(), end});
        }
        List<Long> c = new ArrayList<>(); c.add(start); causes.add(Segment.Cause.ANCHOR);
        for (long[] r : runs) {
            if (r[0] > start) { c.add(r[0]); causes.add(Segment.Cause.BURN_START); }
            if (r[1] != Long.MAX_VALUE) { c.add(r[1]); causes.add(r[1] == x ? Segment.Cause.PROPELLANT_EXHAUSTED : Segment.Cause.BURN_END); }
        }
        cuts = c.stream().mapToLong(Long::longValue).toArray();
    }
    @Override public long start() { return start; }
    @Override public Segment segment(long t) {
        Check.at(t, start);
        int i = 0; while (i + 1 < cuts.length && cuts[i + 1] <= t) i++;
        return new Segment(cuts[i], i + 1 < cuts.length ? cuts[i + 1] : Long.MAX_VALUE, body, mu, MODEL, false, causes.get(i));
    }
    @Override public TrajectoryResult at(long t) {
        Check.at(t, start);
        var r = path.at(t);
        if (r instanceof FlightResult.Success s) return new TrajectoryResult.Success(new AstroState(body, t, s.state().state()), OptionalDouble.of(s.state().propellant()), s.accuracyGuaranteed() && !lost);
        var f = (FlightResult.Failure) r;
        return new TrajectoryResult.Failure(f.reason() + " " + f.message());
    }
    @Override public Optional<Bound> bound(long from, long to) {
        Check.at(from, start);
        Segment seg = segment(from);
        if (from > to || to > seg.end()) throw new IllegalArgumentException("bound");
        long m = from + (to - from) / 2;
        if (!(at(m) instanceof TrajectoryResult.Success s) || !(at(to) instanceof TrajectoryResult.Success last)) return Optional.empty();
        double acc = 0;
        for (Burn b : burns) {
            if (b.start() <= to && b.end() > from && path.at(from) instanceof FlightResult.Success f && f.state().propellant() > 0 && b.start() < seg.end() && b.end() > seg.start())
                acc = Math.max(acc, b.throttle() * propulsion.maxThrust() / (propulsion.dryMass() + last.propellant().getAsDouble()));
        }
        double r = s.state().state().position().norm(), v = s.state().state().velocity().norm();
        double h = Math.max(m - from, to - m) / 1e6;
        double a = mu / (r * r / 4) + acc;
        double d = v * h + a * h * h / 2;
        if (d > r / 2) return Optional.empty();
        double max = (r + d) * (1 + 1e-9);
        return Optional.of(new Bound((r - d) * (1 - 1e-9), max, acc, 0x1p-41 * max));
    }
}
