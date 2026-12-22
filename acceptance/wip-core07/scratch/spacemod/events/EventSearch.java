package spacemod.events;
import java.util.*;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.*;
import spacemod.orbit.*;
import spacemod.trajectory.*;
public final class EventSearch {
    public record Limits(long maxEvaluations) {
        public Limits { if (maxEvaluations < 1000) throw new IllegalArgumentException("limit"); }
        public static Limits defaults() { return new Limits(1_000_000); }
    }
    public enum End { COMPLETE, FAILURE, WORK_LIMIT }
    public record Crossings(boolean insideAtStart, List<Long> instants, long completeThrough, End end, long evaluations) {
        public Crossings { instants = List.copyOf(instants); }
    }
    public record Extremum(Optional<Event> event, double effectiveTolerance, long completeThrough, End end, long evaluations) {}
    private final BodyCatalog catalog; private final BodyTree tree; private final Limits limits;
    public EventSearch(BodyCatalog catalog) { this(catalog, Limits.defaults()); }
    public EventSearch(BodyCatalog catalog, Limits limits) {
        this.catalog = Objects.requireNonNull(catalog); this.limits = Objects.requireNonNull(limits); tree = BodyTree.of(catalog);
    }

    private static final class Counter { long n; }
    private TrajectoryResult at(Trajectory t, long i, Counter c) { c.n++; return t.at(i); }

    private static long validate(Subject a, long from, long to) {
        if (from > to || from < a.trajectory().start()) throw new IllegalArgumentException("span");
        return 0;
    }
    /** first failing instant in [from, to], or MAX */
    private long failure(Trajectory t, long from, long to, Counter c) {
        if (at(t, to, c) instanceof TrajectoryResult.Success) return Long.MAX_VALUE;
        if (at(t, from, c) instanceof TrajectoryResult.Failure) return from;
        long lo = from, hi = to;
        while (hi - lo > 1) { long m = lo + (hi - lo) / 2; if (at(t, m, c) instanceof TrajectoryResult.Failure) hi = m; else lo = m; }
        return hi;
    }
    List<String> chain(String body) {
        List<String> out = new ArrayList<>();
        for (String b = body; b != null; b = catalog.body(b).parentId()) out.add(b);
        return out;
    }
    String common(String x, String y) {
        List<String> cx = chain(x);
        for (String b : chain(y)) if (cx.contains(b)) return b;
        throw new IllegalStateException();
    }
    private record Point(Vector3 p, Vector3 v, double d) {}
    private Point point(Subject a, Subject b, long t, Counter c) {
        AstroState sa = ((TrajectoryResult.Success) at(a.trajectory(), t, c)).state();
        AstroState sb = ((TrajectoryResult.Success) at(b.trajectory(), t, c)).state();
        String root = common(sa.body(), sb.body());
        StateVector x = BodyFrames.convert(tree, sa, root).state(), y = BodyFrames.convert(tree, sb, root).state();
        Vector3 p = x.position().minus(y.position());
        return new Point(p, x.velocity().minus(y.velocity()), p.norm());
    }
    double distance(Subject a, Subject b, long t) { return point(a, b, t, new Counter()).d(); }

    /** low, high bounds of d over [lo, hi] without margin, plus margin */
    private record Range(double low, double high, double margin) {}
    private Range range(Subject a, Subject b, long lo, long hi, Counter c, Map<Long, Point> cache) {
        Segment sa = a.trajectory().segment(lo), sb = b.trajectory().segment(lo);
        c.n += 2;
        Optional<Bound> ba = a.trajectory().bound(lo, hi), bb = b.trajectory().bound(lo, hi);
        if (ba.isEmpty() || bb.isEmpty()) return null;
        Bound x = ba.get(), y = bb.get();
        boolean same = sa.body().equals(sb.body());
        double extra = 0, far = Math.max(x.maxDistance(), y.maxDistance());
        if (!same) {
            String root = common(sa.body(), sb.body());
            for (String body : new String[] {sa.body(), sb.body()}) {
                for (String q = body; !q.equals(root); q = catalog.body(q).parentId()) {
                    var o = catalog.body(q).orbit();
                    double peri = o.semiMajorAxis() * (1 - o.eccentricity());
                    extra += catalog.body(catalog.body(q).parentId()).mu() / (peri * peri);
                    far += o.semiMajorAxis() * (1 + o.eccentricity());
                }
            }
        }
        double margin = 2 * (x.error() + y.error()) + 0x1p-41 * far + 1e-13;
        if (same) {
            double gap = Math.max(x.minDistance() - y.maxDistance(), y.minDistance() - x.maxDistance());
            double reach = x.maxDistance() + y.maxDistance();
            if (gap > 0) {
                // shells apart
                Range r = new Range(gap, reach, margin);
                if (r.low > 0) shell = r;
            } else shell = null;
        } else shell = null;
        long m = lo + (hi - lo) / 2;
        Point p = cache.get(m);
        if (p == null) { p = point(a, b, m, c); }
        double h = Math.max(m - lo, hi - m) / 1e6;
        double acc = x.otherAcceleration() + y.otherAcceleration() + extra
            + (sa.mu() > 0 ? sa.mu() / (x.minDistance() * x.minDistance()) : 0)
            + (sb.mu() > 0 ? sb.mu() / (y.minDistance() * y.minDistance()) : 0);
        double curve = acc * h * h / 2;
        double vv = p.v().dot(p.v());
        double tau = vv == 0 ? 0 : Math.max(-h, Math.min(h, -p.p().dot(p.v()) / vv));
        double low = p.p().plus(p.v().scale(tau)).norm() - curve;
        double high = Math.max(p.p().plus(p.v().scale(-h)).norm(), p.p().plus(p.v().scale(h)).norm()) + curve;
        if (same && sa.mu() > 0 && sa.mu() == sb.mu() && sa.body().equals(sb.body())) {
            double r = Math.min(x.minDistance(), y.minDistance());
            double dm = high, rho2 = r * r - dm * dm / 4;
            if (rho2 > 0) {
                double tidal = 2 * sa.mu() * dm / Math.pow(rho2, 1.5) + x.otherAcceleration() + y.otherAcceleration();
                if (tidal < acc) {
                    double cv = tidal * h * h / 2;
                    low = p.p().plus(p.v().scale(tau)).norm() - cv;
                    high = high - curve + cv;
                }
            }
        }
        if (same) {
            double gap = Math.max(x.minDistance() - y.maxDistance(), y.minDistance() - x.maxDistance());
            low = Math.max(low, gap);
            high = Math.min(high, x.maxDistance() + y.maxDistance());
        }
        return new Range(low, high, margin);
    }
    private Range shell;

    private long segEnd(Subject a, Subject b, long t, long to) {
        return Math.min(to, Math.min(a.trajectory().segment(t).end(), b.trajectory().segment(t).end()));
    }

    public Crossings crossings(Subject a, Subject b, double threshold, long from, long to) {
        Objects.requireNonNull(a); Objects.requireNonNull(b);
        validate(a, from, to); validate(b, from, to);
        if (!(threshold >= 0) || !Double.isFinite(threshold)) throw new IllegalArgumentException("threshold");
        return new EventSearch(catalog, limits).run(a, b, threshold, from, to);
    }
    private Crossings run(Subject a, Subject b, double threshold, long from, long to) {
        Counter c = new Counter();
        long fail = Math.min(failure(a.trajectory(), from, to, c), failure(b.trajectory(), from, to, c));
        End end = End.COMPLETE; long last = to;
        if (fail != Long.MAX_VALUE) { end = End.FAILURE; last = Math.max(from, fail - 1); if (fail == from) return new Crossings(false, List.of(), from, end, c.n); }
        boolean inside = point(a, b, from, c).d() <= threshold;
        List<Long> out = new ArrayList<>();
        Deque<long[]> stack = new ArrayDeque<>();
        List<long[]> pieces = new ArrayList<>();
        long t = from;
        while (t < last) {
            long e = segEnd(a, b, t, last);
            pieces.add(new long[] {t, e}); t = e;
            if (c.n > limits.maxEvaluations()) break;
        }
        for (long[] piece : pieces) {
            stack.push(piece);
            while (!stack.isEmpty()) {
                long[] n = stack.pop(); long lo = n[0], hi = n[1];
                if (c.n > limits.maxEvaluations()) {
                    long done = lo;
                    return new Crossings(inside, out, done, End.WORK_LIMIT, c.n);
                }
                if (hi - lo == 1) {
                    boolean x = point(a, b, lo, c).d() <= threshold, y = point(a, b, hi, c).d() <= threshold;
                    if (x != y) out.add(hi);
                    continue;
                }
                Range r = range(a, b, lo, hi, c, Map.of());
                if (r != null && (r.low() > threshold + r.margin() || r.high() <= threshold - r.margin())) continue;
                long m = lo + (hi - lo) / 2;
                stack.push(new long[] {m, hi}); stack.push(new long[] {lo, m});
            }
        }
        return new Crossings(inside, out, last, end, c.n);
    }

    public Extremum extremum(Subject a, Subject b, boolean minimum, long from, long to, double tolerance) {
        Objects.requireNonNull(a); Objects.requireNonNull(b);
        validate(a, from, to); validate(b, from, to);
        if (!(tolerance >= 0) || !Double.isFinite(tolerance)) throw new IllegalArgumentException("tolerance");
        Counter c = new Counter();
        long fail = Math.min(failure(a.trajectory(), from, to, c), failure(b.trajectory(), from, to, c));
        End end = End.COMPLETE; long last = to;
        if (fail != Long.MAX_VALUE) { end = End.FAILURE; last = Math.max(from, fail - 1); if (fail == from) return new Extremum(Optional.empty(), tolerance, from, end, c.n); }
        double sign = minimum ? 1 : -1;
        double margin = 0;
        long t = from;
        List<long[]> pieces = new ArrayList<>();
        while (t < last) {
            long e = segEnd(a, b, t, last); pieces.add(new long[] {t, e});
            Range r = range(a, b, t, e, c, Map.of());
            if (r != null) margin = Math.max(margin, r.margin());
            t = e;
        }
        double effective = Math.max(tolerance, margin);
        long best = from; double value = sign * point(a, b, from, c).d();
        double v = sign * point(a, b, last, c).d(); if (v < value) { value = v; best = last; }
        PriorityQueue<double[]> queue = new PriorityQueue<>((x, y) -> Double.compare(x[0], y[0]));
        List<long[]> nodes = new ArrayList<>();
        for (long[] p : pieces) { nodes.add(p); queue.add(new double[] {-Double.MAX_VALUE, nodes.size() - 1}); }
        while (!queue.isEmpty()) {
            double[] top = queue.poll();
            if (top[0] >= value - effective) break;
            long[] n = nodes.get((int) top[1]); long lo = n[0], hi = n[1];
            if (c.n > limits.maxEvaluations()) { end = End.WORK_LIMIT; last = lo; break; }
            if (hi - lo <= 1) continue;
            long m = lo + (hi - lo) / 2;
            v = sign * point(a, b, m, c).d(); if (v < value) { value = v; best = m; }
            for (long[] child : new long[][] {{lo, m}, {m, hi}}) {
                if (child[1] - child[0] <= 1) continue;
                Range r = range(a, b, child[0], child[1], c, Map.of());
                double bound = r == null ? -Double.MAX_VALUE : minimum ? r.low() : -r.high();
                if (bound < value - effective) { nodes.add(child); queue.add(new double[] {bound, nodes.size() - 1}); }
            }
        }
        boolean centre = isCentre(a, from) || isCentre(b, from);
        EventKind kind = !minimum ? EventKind.FARTHEST : centre ? EventKind.NEAREST : EventKind.CLOSEST_APPROACH;
        Event event = event(kind, best, a, b, 0, false);
        return new Extremum(Optional.of(event), effective, last, end, c.n);
    }
    private static boolean isCentre(Subject s, long t) { return s.trajectory().segment(t).model().equals(BodyTrajectories.CENTRE_MODEL); }
    private boolean isBody(Subject s) { return catalog.bodies().stream().anyMatch(x -> x.id().equals(s.id())); }

    SubjectState stateOf(Subject s, long t) {
        if (isBody(s)) {
            String parent = catalog.body(s.id()).parentId();
            AstroState st = parent == null ? new AstroState(s.id(), t, new StateVector(Vector3.ZERO, Vector3.ZERO))
                : new AstroState(parent, t, catalog.state(s.id(), t));
            return new SubjectState(st, true, s.revision());
        }
        var r = s.trajectory().at(t);
        if (!(r instanceof TrajectoryResult.Success)) r = s.trajectory().at(t - 1);
        var ok = (TrajectoryResult.Success) r;
        return new SubjectState(ok.state(), ok.accuracyGuaranteed(), s.revision());
    }
    Event event(EventKind kind, long t, Subject a, Subject b, double parameter, boolean initial) {
        if (b != null && (isBody(a) && !isBody(b) || isBody(a) == isBody(b) && a.id().compareTo(b.id()) > 0)) { Subject x = a; a = b; b = x; }
        List<String> ids = b == null ? List.of(a.id()) : List.of(a.id(), b.id());
        List<SubjectState> states = b == null ? List.of(stateOf(a, t)) : List.of(stateOf(a, t), stateOf(b, t));
        double value = b == null ? 0 : distance(a, b, t);
        return new Event(kind, t, ids, parameter, value, states, initial);
    }

    public List<Event> apsides(Subject object, long from, long to) {
        Objects.requireNonNull(object);
        if (!(object.trajectory() instanceof KeplerCoast coast)) throw new IllegalArgumentException("not a coast");
        validate(object, from, to);
        List<Event> out = new ArrayList<>();
        long hop = KeplerCoast.HOP_MICROS;
        for (long k = Math.max(0, (from - coast.start()) / hop); coast.start() + k * hop < to; k++) {
            long start = coast.start() + k * hop;
            if (!(coast.at(start) instanceof TrajectoryResult.Success s)) break;
            Segment seg = coast.segment(start);
            double mu = seg.mu();
            Vector3 r = s.state().state().position(), v = s.state().state().velocity();
            double r0 = r.norm(), alpha = 2 / r0 - v.dot(v) / mu, rv = r.dot(v);
            double abs = Math.abs(alpha), n = Math.sqrt(mu * abs * abs * abs);
            double ecos = 1 - r0 * alpha, esin = rv * Math.sqrt(abs / mu);
            double e, m0;
            if (alpha > 0) { e = Math.hypot(ecos, esin); m0 = Math.atan2(esin, ecos) - esin; }
            else { e = Math.sqrt(ecos * ecos - esin * esin); double x = esin / e; m0 = esin - Math.log(x + Math.sqrt(x * x + 1)); }
            if (e < 1e-3) continue;
            double tp = -m0 / n * 1e6;
            List<double[]> found = new ArrayList<>();
            double lo = Math.max(from, start) - start - 1, hi = Math.min(to - start, hop);
            if (alpha > 0) {
                double period = 2 * Math.PI / n * 1e6;
                for (double j = Math.floor((lo - tp) / period) - 1; tp + j * period <= hi + period; j++) {
                    found.add(new double[] {tp + j * period, 0, (1 - e) / alpha});
                    found.add(new double[] {tp + (j + 0.5) * period, 1, (1 + e) / alpha});
                }
            } else found.add(new double[] {tp, 0, (1 - e) / alpha});
            found.sort((x, y) -> Double.compare(x[0], y[0]));
            for (double[] f : found) {
                long rel = Math.round(f[0]); long at = start + rel;
                if (rel < 0 || rel >= hop || at <= from || at > to) continue;
                if (!(coast.at(at) instanceof TrajectoryResult.Success)) continue;
                Subject body = Subject.body(catalog, seg.body());
                out.add(new Event(f[1] == 0 ? EventKind.PERIAPSIS : EventKind.APOAPSIS, at, List.of(object.id(), body.id()), 0, f[2],
                    List.of(stateOf(object, at), stateOf(body, at)), false));
            }
        }
        return out;
    }
}
