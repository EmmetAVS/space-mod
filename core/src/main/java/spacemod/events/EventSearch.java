package spacemod.events;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * Searches that find events over any interval from a trajectory's state at an instant and its
 * bounds over an interval, never from orbital elements and never by sampling (CORE-04 §5,
 * CORE-07 R5 to R7).
 *
 * <p>The distance {@code d(t)} between two subjects is defined by R4: both states are converted
 * with {@link BodyFrames#convert} to the frame of the nearest common ancestor of their central
 * bodies and subtracted. A search reports every integer instant at which the computed
 * {@code d} is on a different side of a threshold from the instant before, so the answer does not
 * depend on how a span is divided.
 *
 * <p>How an interval {@code [a, b]} is ruled out, with {@code m} its integer midpoint, {@code h} the
 * larger of {@code m - a} and {@code b - m} in seconds, {@code p, v} the relative position and
 * velocity at {@code m} and {@code A} a bound on the relative acceleration: by B2 every {@code p(t)}
 * lies within {@code A h²/2 + error} of the segment {@code p + v τ}, {@code |τ| <= h}, so the
 * distance lies between that segment's distance from the origin and its larger end distance, each
 * widened by {@code A h²/2 + margin}. If that range lies wholly on one side of the threshold the
 * interval holds no change of side. Otherwise it is halved; at 8 microseconds or less every instant
 * is evaluated. The margin is the providers' own {@code error} plus room for this class's rounding.
 *
 * <p>B2 is not promised where a subject leaves the smooth range (R3.4): closer to its central body's
 * centre than half the radius, or without an accuracy guarantee it had. An interval that starts in
 * the range and may leave it is therefore never ruled out by B2, only halved, so that everything up
 * to the first instant outside is exact. After that instant changes of side may be missed, but none
 * is reported that is not one: an instant is reported only if the computed sides there and one
 * microsecond before differ.
 *
 * <p>Instances are immutable and thread-safe.
 */
public final class EventSearch {

    /** The most calls to {@code at} and {@code bound} one search makes, give or take one node. */
    public record Limits(long maxEvaluations) {
        public Limits {
            if (maxEvaluations < 1000) {
                throw new IllegalArgumentException(
                        "maxEvaluations must be at least 1000: " + maxEvaluations);
            }
        }

        public static Limits defaults() {
            return new Limits(1_000_000L);
        }
    }

    /** Why a search stopped. */
    public enum End { COMPLETE, FAILURE, WORK_LIMIT }

    /**
     * @param insideAtStart whether {@code d(from) <= threshold}
     * @param instants every instant in {@code (from, completeThrough]} at which the side changes
     * @param completeThrough the instant through which the result is exact
     * @param end why the search stopped
     * @param evaluations calls made to {@code at} and {@code bound}
     */
    public record Crossings(boolean insideAtStart, List<Long> instants, long completeThrough,
            End end, long evaluations) {
        public Crossings {
            instants = List.copyOf(instants);
        }
    }

    /**
     * @param event the extremum over {@code [from, completeThrough]}, empty only if no state exists
     *     at {@code from}
     * @param effectiveTolerance the tolerance the result is within: the requested one, or the
     *     search's margin if that is larger
     */
    public record Extremum(Optional<Event> event, double effectiveTolerance, long completeThrough,
            End end, long evaluations) {}

    /** Up to this many microseconds an interval is evaluated instant by instant. */
    private static final long DIRECT = 8;
    /** Room, as a fraction of the larger distance from the comparison body, for rounding. */
    private static final double ROUNDING = 0x1p-46;
    /** Absolute room for rounding, m. */
    private static final double ABSOLUTE = 1e-13;
    private static final int MAX_CHAIN = 64;

    private final BodyCatalog catalog;
    private final BodyTree tree;
    private final Limits limits;
    /** Each body followed by its ancestors. */
    private final Map<String, List<String>> chains = new HashMap<>();

    public EventSearch(BodyCatalog catalog) {
        this(catalog, Limits.defaults());
    }

    public EventSearch(BodyCatalog catalog, Limits limits) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.limits = Objects.requireNonNull(limits, "limits");
        this.tree = BodyTree.of(catalog);
        for (Body body : catalog.bodies()) {
            List<String> chain = new ArrayList<>();
            for (String b = body.id(); b != null && chain.size() < MAX_CHAIN;
                    b = catalog.body(b).parentId()) {
                chain.add(b);
            }
            chains.put(body.id(), List.copyOf(chain));
        }
    }

    BodyCatalog catalog() {
        return catalog;
    }

    // ---- public searches ----

    /**
     * Every change of side of {@code d(t) <= threshold} in {@code (from, to]} (R5).
     *
     * @throws IllegalArgumentException for a negative or non-finite threshold, {@code from > to}, or
     *     a time before either subject's start
     */
    public Crossings crossings(Subject a, Subject b, double threshold, long from, long to) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        if (!(threshold >= 0.0 && threshold < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("threshold must be finite and >= 0: " + threshold);
        }
        checkSpan(a, b, from, to);
        Pair pair = new Pair(a, b, from, to);
        double first = pair.distance(from);
        if (Double.isNaN(first)) {
            return new Crossings(false, List.of(), from, End.FAILURE, pair.evaluations);
        }
        Sweep sweep = new Sweep(pair, threshold, from, first <= threshold);
        long end = to;
        boolean failed = false;
        End how = End.COMPLETE;
        // A state that is missing stays missing (P4), so one look at the end of the span tells
        // whether any instant of it has none; an excluded interval could otherwise hide the gap.
        if (to > from && Double.isNaN(pair.distance(to))) {
            end = Math.max(from, pair.firstFailure(from, to) - 1);
            failed = true;
        }
        while (sweep.lastT < end) {
            try {
                sweep.run(end);
            } catch (Stop stop) {
                if (stop.workLimit) {
                    how = End.WORK_LIMIT;
                    break;
                }
                long failure = pair.firstFailure(from, stop.at);
                end = Math.max(from, failure - 1);
                failed = true;
            }
        }
        if (how == End.COMPLETE && failed) {
            how = End.FAILURE;
        }
        long through = how == End.WORK_LIMIT ? sweep.lastT : end;
        return new Crossings(sweep.insideAtStart, sweep.instants, through, how, pair.evaluations);
    }

    /**
     * The instant in {@code [from, to]} at which {@code d} is within the effective tolerance of its
     * least (or greatest) value (R6).
     */
    public Extremum extremum(Subject a, Subject b, boolean minimum, long from, long to,
            double tolerance) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        if (!(tolerance >= 0.0 && tolerance < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(
                    "tolerance must be finite and >= 0: " + tolerance);
        }
        checkSpan(a, b, from, to);
        Pair pair = new Pair(a, b, from, to);
        double first = pair.distance(from);
        if (Double.isNaN(first)) {
            return new Extremum(Optional.empty(), tolerance, from, End.FAILURE, pair.evaluations);
        }
        long end = to;
        boolean failed = false;
        // Searches of a shorter prefix, made when not even the first piece fits, share the limit.
        long remaining = limits.maxEvaluations();
        while (true) {
            Optimum best = new Optimum(pair, minimum, tolerance, from, first);
            long done = from;
            Optimum committed = best.copy();
            long before = pair.evaluations;
            pair.budget(remaining - remaining / 8);
            try {
                while (done < end) {
                    long hi = pair.pieceEnd(done, end);
                    // Pieces double in length, so that a work limit leaves a prefix that is done.
                    long grow = Math.max(1_000_000L, done - from);
                    if (grow > 0 && grow < hi - done) {
                        hi = done + grow;
                    }
                    best.piece(done, hi);
                    done = hi;
                    committed = best.copy();
                }
                return result(a, b, minimum, committed, done,
                        failed ? End.FAILURE : End.COMPLETE, pair);
            } catch (Stop stop) {
                if (!stop.workLimit) {
                    long failure = pair.firstFailure(from, stop.at);
                    end = Math.max(from, failure - 1);
                    failed = true;
                } else if (done > from || remaining < 16 || end == from) {
                    return result(a, b, minimum, committed, done, End.WORK_LIMIT, pair);
                } else {
                    // Not even the first piece fits in the budget: search a shorter prefix.
                    remaining -= pair.evaluations - before;
                    end = from + Math.max(1, (end - from) / 8);
                    failed = false;
                }
            }
        }
    }

    private Extremum result(Subject a, Subject b, boolean minimum, Optimum best, long through,
            End end, Pair pair) {
        EventKind kind = minimum ? (a.isBody() || b.isBody() ? EventKind.NEAREST
                : EventKind.CLOSEST_APPROACH) : EventKind.FARTHEST;
        Event event = event(kind, a, b, best.instant, 0.0, best.value, false).orElse(null);
        return new Extremum(Optional.ofNullable(event), best.effective, through, end,
                pair.evaluations);
    }

    /**
     * The periapsis and apoapsis events of a Kepler coast in {@code (from, to]}, with the object
     * and its central body as subjects (R7).
     *
     * @throws IllegalArgumentException if the object's trajectory is not a {@link KeplerCoast}
     */
    public List<Event> apsides(Subject object, long from, long to) {
        Objects.requireNonNull(object, "object");
        if (!(object.trajectory() instanceof KeplerCoast coast)) {
            throw new IllegalArgumentException("apsides need a KeplerCoast trajectory");
        }
        if (from > to) {
            throw new IllegalArgumentException("from " + from + " is after to " + to);
        }
        if (from < coast.start()) {
            throw new IllegalArgumentException(
                    "from " + from + " is before the start " + coast.start());
        }
        List<Event> events = new ArrayList<>();
        for (Apsides.Apsis apsis : Apsides.in(coast, from, to)) {
            Segment segment = coast.segment(apsis.instant());
            if (!(coast.at(apsis.instant()) instanceof TrajectoryResult.Success s)) {
                continue;
            }
            SubjectState objectState = new SubjectState(s.state(), s.accuracyGuaranteed(),
                    object.revision());
            events.add(new Event(apsis.kind(), apsis.instant(),
                    List.of(object.id(), segment.body()), 0.0, apsis.distance(),
                    List.of(objectState, bodyState(segment.body(), apsis.instant())), false));
        }
        events.sort(Event.ORDER);
        return events;
    }

    // ---- helpers shared with the schedule ----

    /** {@code d(t)} of R4, or empty if either subject has no state at {@code t}. */
    java.util.OptionalDouble distanceAt(Subject a, Subject b, long t) {
        double d = new Pair(a, b, t, t).distance(t);
        return Double.isNaN(d) ? java.util.OptionalDouble.empty()
                : java.util.OptionalDouble.of(d);
    }

    /** An event about two subjects at {@code t}, in subject order; empty if a state is missing. */
    Optional<Event> event(EventKind kind, Subject a, Subject b, long t, double parameter,
            double value, boolean initial) {
        Subject first = a;
        Subject second = b;
        if (precedes(b, a)) {
            first = b;
            second = a;
        }
        Optional<SubjectState> sa = stateOf(first, t);
        Optional<SubjectState> sb = stateOf(second, t);
        if (sa.isEmpty() || sb.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Event(kind, t, List.of(first.id(), second.id()), parameter, value,
                List.of(sa.get(), sb.get()), initial));
    }

    /** An event about one object at {@code t}. */
    Event singleEvent(EventKind kind, Subject object, long t, double parameter, SubjectState state) {
        return new Event(kind, t, List.of(object.id()), parameter, 0.0, List.of(state), false);
    }

    /** The subject's state at {@code t} as an event reports it. */
    Optional<SubjectState> stateOf(Subject s, long t) {
        if (s.isBody()) {
            return Optional.of(bodyState(s.id(), t));
        }
        if (s.trajectory().at(t) instanceof TrajectoryResult.Success ok) {
            return Optional.of(new SubjectState(ok.state(), ok.accuracyGuaranteed(), s.revision()));
        }
        return Optional.empty();
    }

    private SubjectState bodyState(String body, long t) {
        String parent = catalog.body(body).parentId();
        AstroState state = parent == null
                ? new AstroState(body, t, new StateVector(Vector3.ZERO, Vector3.ZERO))
                : new AstroState(parent, t, catalog.state(body, t));
        return new SubjectState(state, true, 0L);
    }

    /** Whether {@code x} is listed before {@code y} in an event: objects first, then by id. */
    private static boolean precedes(Subject x, Subject y) {
        if (x.isBody() != y.isBody()) {
            return !x.isBody();
        }
        return x.id().compareTo(y.id()) < 0;
    }

    private static void checkSpan(Subject a, Subject b, long from, long to) {
        if (from > to) {
            throw new IllegalArgumentException("from " + from + " is after to " + to);
        }
        if (from < a.trajectory().start() || from < b.trajectory().start()) {
            throw new IllegalArgumentException("from " + from + " is before a subject's start");
        }
    }

    // ---- the pair of subjects a search looks at ----

    /** Thrown to stop a sweep: a state is missing at {@code at}, or the work limit is reached. */
    private static final class Stop extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final boolean workLimit;
        final long at;

        Stop(boolean workLimit, long at) {
            super(null, null, false, false);
            this.workLimit = workLimit;
            this.at = at;
        }
    }

    private record Mid(Vector3 p, Vector3 v, double d) {}

    /**
     * What the two subjects' bounds over an interval give: the acceleration of the relative
     * motion, the margin, and (for subjects about one body) the range of the distance between the
     * shells.
     */
    private record Bounds(double accel, double other, double mu, double minDistance,
            boolean tidal, double margin, boolean shells, double shellLow, double shellHigh,
            Segment segmentA, Segment segmentB, double nearestA, double nearestB) {}

    private final class Pair {
        final Subject a;
        final Subject b;
        long evaluations;
        private long limit;
        /** The span searched. */
        private final long from;
        private final long to;
        /** For each subject, the answer of {@link #guaranteeLost}, or null until asked. */
        private final Long[] lost = new Long[2];

        Pair(Subject a, Subject b, long from, long to) {
            this.a = a;
            this.b = b;
            this.from = from;
            this.to = to;
            budget();
        }

        /** Starts a fresh work budget. */
        void budget() {
            budget(limits.maxEvaluations());
        }

        /** Starts a work budget of the given number of calls. */
        void budget(long calls) {
            limit = evaluations + calls;
        }

        void checkLimit() {
            if (evaluations > limit) {
                throw new Stop(true, 0);
            }
        }

        TrajectoryResult at(Subject s, long t) {
            evaluations++;
            return s.trajectory().at(t);
        }

        Optional<Bound> bound(Trajectory tr, long lo, long hi) {
            evaluations++;
            return tr.bound(lo, hi);
        }

        /** The nearest common ancestor of two bodies, as {@link BodyFrames#convert} finds it. */
        String common(String x, String y) {
            if (x.equals(y)) {
                return x;
            }
            Set<String> ofY = new HashSet<>(chains.get(y));
            for (String c : chains.get(x)) {
                if (ofY.contains(c)) {
                    return c;
                }
            }
            throw new IllegalArgumentException(x + " and " + y + " have no common ancestor");
        }

        /** R4's {@code d(t)}, or NaN if a state is missing. */
        double distance(long t) {
            TrajectoryResult ra = at(a, t);
            TrajectoryResult rb = at(b, t);
            if (!(ra instanceof TrajectoryResult.Success sa)
                    || !(rb instanceof TrajectoryResult.Success sb)) {
                return Double.NaN;
            }
            Mid mid = relative(sa.state(), sb.state());
            return mid == null ? Double.NaN : mid.d;
        }

        /** Relative position, velocity and distance in the common frame; null if not computable. */
        Mid relative(AstroState sa, AstroState sb) {
            try {
                String c = common(sa.body(), sb.body());
                AstroState pa = BodyFrames.convert(tree, sa, c);
                AstroState pb = BodyFrames.convert(tree, sb, c);
                Vector3 p = pa.state().position().minus(pb.state().position());
                Vector3 v = pa.state().velocity().minus(pb.state().velocity());
                return new Mid(p, v, p.norm());
            } catch (ArithmeticException | IllegalArgumentException e) {
                return null;
            }
        }

        /** The first instant in {@code (ok, bad]} at which a state is missing; {@code bad} fails. */
        long firstFailure(long ok, long bad) {
            long good = ok;
            long failing = bad;
            while (failing - good > 1) {
                long middle = good + ((failing - good) >>> 1);
                if (Double.isNaN(distance(middle))) {
                    failing = middle;
                } else {
                    good = middle;
                }
            }
            return failing;
        }

        /**
         * The end of the piece of {@code (lo, end]} that starts at {@code lo}: no later than either
         * subject's segment ends, and cut so that a change of central body at a boundary is handled
         * by a one-microsecond piece, for which no bound is used.
         */
        long pieceEnd(long lo, long end) {
            long ea = a.trajectory().segment(lo).end();
            long eb = b.trajectory().segment(lo).end();
            long hi = Math.min(end, Math.min(ea, eb));
            if (Long.compareUnsigned(hi - lo, 1) > 0 && (hi == ea || hi == eb)
                    && bodyChanges(a, hi) | bodyChanges(b, hi)) {
                hi = hi - 1;
            }
            return hi;
        }

        private boolean bodyChanges(Subject s, long boundary) {
            Trajectory tr = s.trajectory();
            return !tr.segment(boundary).body().equals(tr.segment(boundary - 1).body());
        }

        /** The bounds over {@code [lo, hi]}, or null if either subject has none. */
        Bounds bounds(long lo, long hi) {
            Optional<Bound> ob = bound(a.trajectory(), lo, hi);
            Optional<Bound> oc = bound(b.trajectory(), lo, hi);
            if (ob.isEmpty() || oc.isEmpty()) {
                return null;
            }
            Bound ba = ob.get();
            Bound bb = oc.get();
            Segment sa = a.trajectory().segment(lo);
            Segment sb = b.trajectory().segment(lo);
            String c = common(sa.body(), sb.body());
            double accel = accel(sa, ba) + accel(sb, bb);
            double error = ba.error() + bb.error();
            double scaleA = ba.maxDistance();
            double scaleB = bb.maxDistance();
            for (int side = 0; side < 2; side++) {
                String body = side == 0 ? sa.body() : sb.body();
                for (String y : chains.get(body)) {
                    if (y.equals(c)) {
                        break;
                    }
                    Optional<Bound> by = bound(BodyTrajectories.of(catalog, y), lo, hi);
                    if (by.isEmpty()) {
                        return null;
                    }
                    Bound r = by.get();
                    double min = r.minDistance();
                    accel += catalog.body(catalog.body(y).parentId()).mu() / (min * min)
                            + r.otherAcceleration();
                    error += r.error();
                    if (side == 0) {
                        scaleA += r.maxDistance();
                    } else {
                        scaleB += r.maxDistance();
                    }
                }
            }
            double margin = error + ROUNDING * Math.max(scaleA, scaleB) + ABSOLUTE;
            boolean sameBody = sa.body().equals(sb.body());
            double shellLow = Math.max(0.0, Math.max(ba.minDistance() - bb.maxDistance(),
                    bb.minDistance() - ba.maxDistance()));
            double shellHigh = ba.maxDistance() + bb.maxDistance();
            boolean tidal = sameBody && sa.mu() > 0.0 && sa.mu() == sb.mu();
            return new Bounds(accel, ba.otherAcceleration() + bb.otherAcceleration(), sa.mu(),
                    Math.min(ba.minDistance(), bb.minDistance()), tidal, margin, sameBody,
                    shellLow, shellHigh, sa, sb, ba.minDistance(), bb.minDistance());
        }

        /**
         * Whether a subject that is in the smooth range at {@code lo} may be outside it somewhere in
         * {@code (lo, hi]}, so that B2 cannot rule the interval out. An interval whose start is
         * already outside is treated as any other: it lies after the first instant outside.
         */
        boolean mayLeaveSmoothRange(Bounds bd, long lo, long hi) {
            return mayLeave(0, a, bd.segmentA, bd.nearestA, lo, hi)
                    || mayLeave(1, b, bd.segmentB, bd.nearestB, lo, hi);
        }

        private boolean mayLeave(int side, Subject s, Segment segment, double nearest, long lo,
                long hi) {
            // Without gravity there is no smooth range to leave; a body's centre is such a case.
            if (!(segment.mu() > 0.0)) {
                return false;
            }
            double half = catalog.body(segment.body()).radius() / 2;
            if (nearest < half && at(s, lo) instanceof TrajectoryResult.Success start
                    && start.state().state().position().norm() >= half) {
                return true;
            }
            long gone = guaranteeLost(side, s);
            return lo < gone && gone <= hi;
        }

        /**
         * The first instant in {@code (from, to]} without the accuracy guarantee that the subject
         * has at {@code from}, found by halving (P4: once lost, always lost); the largest long if it
         * keeps it or never had it. A missing state counts as no guarantee.
         */
        private long guaranteeLost(int side, Subject s) {
            if (lost[side] == null) {
                long good = from;
                long bad = to;
                if (guaranteed(s, to) || !guaranteed(s, from)) {
                    bad = Long.MAX_VALUE;
                } else {
                    while (bad - good > 1) {
                        long middle = good + ((bad - good) >>> 1);
                        if (guaranteed(s, middle)) {
                            good = middle;
                        } else {
                            bad = middle;
                        }
                    }
                }
                lost[side] = bad;
            }
            return lost[side];
        }

        private boolean guaranteed(Subject s, long t) {
            return at(s, t) instanceof TrajectoryResult.Success ok && ok.accuracyGuaranteed();
        }

        private double accel(Segment s, Bound b) {
            double gravity = 0.0;
            if (s.mu() > 0.0) {
                gravity = s.mu() / (b.minDistance() * b.minDistance());
            }
            return b.otherAcceleration() + gravity;
        }

        /** The states at {@code m}, as relative position and velocity; null if one is missing. */
        Mid mid(long m) {
            TrajectoryResult ra = at(a, m);
            TrajectoryResult rb = at(b, m);
            if (!(ra instanceof TrajectoryResult.Success sa)
                    || !(rb instanceof TrajectoryResult.Success sb)) {
                return null;
            }
            return relative(sa.state(), sb.state());
        }

        /** {@code [low, high]} bounds on {@code d} over {@code [lo, hi]}, margin included. */
        double[] enclose(Bounds bd, Mid mid, long lo, long hi, long m) {
            long half = Math.max(m - lo, hi - m);
            double hs = half / 1e6;
            double accel = bd.accel;
            if (bd.tidal) {
                double dMax = range(mid.p, mid.v, hs, bd.accel, 0.0)[1];
                double rho2 = bd.minDistance * bd.minDistance - dMax * dMax / 4;
                if (rho2 > 0.0) {
                    double rho = Math.sqrt(rho2);
                    accel = Math.min(accel, 2 * bd.mu * dMax / (rho * rho * rho) + bd.other);
                }
            }
            return range(mid.p, mid.v, hs, accel, bd.margin);
        }
    }

    /**
     * Bounds on {@code |q(t)|} for {@code |t - m| <= h}, where {@code q} is within
     * {@code accel h²/2 + margin} of {@code p + v τ}.
     */
    private static double[] range(Vector3 p, Vector3 v, double h, double accel, double margin) {
        double vv = v.dot(v);
        double tau = vv == 0.0 ? 0.0 : Math.max(-h, Math.min(h, -p.dot(v) / vv));
        double near = p.plus(v.scale(tau)).norm();
        double far = Math.max(p.plus(v.scale(h)).norm(), p.minus(v.scale(h)).norm());
        double widen = 0.5 * accel * h * h + margin;
        double low = Math.max(0.0, near - widen);
        double high = far + widen;
        if (Double.isNaN(low) || Double.isNaN(high)) {
            return new double[] {0.0, Double.POSITIVE_INFINITY};
        }
        return new double[] {low, high};
    }

    // ---- the crossing sweep ----

    private final class Sweep {
        final Pair pair;
        final double threshold;
        final boolean insideAtStart;
        final List<Long> instants = new ArrayList<>();
        /** Everything in (from, lastT] is decided; {@code lastInside} is the side at lastT. */
        long lastT;
        boolean lastInside;
        /**
         * Whether {@code lastInside} was computed from the states at lastT rather than concluded
         * from an enclosure, which after the smooth range may be wrong.
         */
        private boolean computed = true;

        Sweep(Pair pair, double threshold, long from, boolean inside) {
            this.pair = pair;
            this.threshold = threshold;
            this.insideAtStart = inside;
            this.lastT = from;
            this.lastInside = inside;
            pair.budget();
        }

        void run(long end) {
            while (lastT < end) {
                long hi = pair.pieceEnd(lastT, end);
                process(lastT, hi);
            }
        }

        private void process(long lo, long hi) {
            if (Long.compareUnsigned(hi - lo, DIRECT) <= 0) {
                direct(lo, hi);
                return;
            }
            pair.checkLimit();
            Bounds bd = pair.bounds(lo, hi);
            long m = lo + ((hi - lo) >>> 1);
            if (bd != null) {
                if (bd.shells) {
                    if (bd.shellLow - bd.margin > threshold) {
                        settle(hi, false);
                        return;
                    }
                    if (bd.shellHigh + bd.margin <= threshold) {
                        settle(hi, true);
                        return;
                    }
                }
                Mid mid = pair.mid(m);
                if (mid == null) {
                    throw new Stop(false, m);
                }
                double[] e = pair.enclose(bd, mid, lo, hi, m);
                if ((e[0] > threshold || e[1] <= threshold)
                        && !pair.mayLeaveSmoothRange(bd, lo, hi)) {
                    settle(hi, e[1] <= threshold);
                    return;
                }
            }
            process(lo, m);
            process(m, hi);
        }

        private void settle(long hi, boolean inside) {
            lastInside = inside;
            lastT = hi;
            computed = false;
        }

        private boolean insideAt(long t) {
            double d = pair.distance(t);
            if (Double.isNaN(d)) {
                throw new Stop(false, t);
            }
            return d <= threshold;
        }

        private void direct(long lo, long hi) {
            // An instant is a change only against the side computed one microsecond before it.
            if (!computed) {
                lastInside = insideAt(lo);
                computed = true;
            }
            long t = lo;
            while (t != hi) {
                t++;
                pair.checkLimit();
                boolean inside = insideAt(t);
                if (inside != lastInside) {
                    instants.add(t);
                }
                lastInside = inside;
                lastT = t;
            }
        }
    }

    // ---- the extremum search ----

    private final class Optimum {
        final Pair pair;
        final boolean minimum;
        long instant;
        double value;
        double effective;

        Optimum(Pair pair, boolean minimum, double tolerance, long at, double d) {
            this.pair = pair;
            this.minimum = minimum;
            this.effective = tolerance;
            this.instant = at;
            this.value = d;
        }

        Optimum copy() {
            Optimum o = new Optimum(pair, minimum, effective, instant, value);
            return o;
        }

        private void offer(long t, double d) {
            if (minimum ? d < value : d > value) {
                instant = t;
                value = d;
            }
        }

        /** {@code d(lo)} is already offered; offers {@code hi} and everything between. */
        void piece(long lo, long hi) {
            double d = pair.distance(hi);
            if (Double.isNaN(d)) {
                throw new Stop(false, hi);
            }
            offer(hi, d);
            search(lo, hi);
        }

        private void search(long lo, long hi) {
            long width = hi - lo;
            if (Long.compareUnsigned(width, 1) <= 0) {
                return;
            }
            pair.checkLimit();
            if (Long.compareUnsigned(width, DIRECT) <= 0) {
                for (long t = lo + 1; t < hi; t++) {
                    double d = pair.distance(t);
                    if (Double.isNaN(d)) {
                        throw new Stop(false, t);
                    }
                    offer(t, d);
                }
                return;
            }
            Bounds bd = pair.bounds(lo, hi);
            long m = lo + (width >>> 1);
            Mid mid = pair.mid(m);
            if (mid == null) {
                throw new Stop(false, m);
            }
            offer(m, mid.d);
            if (bd != null) {
                double[] e = pair.enclose(bd, mid, lo, hi, m);
                double allowed = Math.max(effective, bd.margin);
                boolean prune = minimum ? e[0] >= value - allowed : e[1] <= value + allowed;
                if (prune && !pair.mayLeaveSmoothRange(bd, lo, hi)) {
                    effective = allowed;
                    return;
                }
            }
            search(lo, m);
            search(m, hi);
        }
    }
}
