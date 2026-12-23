// CORE-04 prototype: interval event search over conservative bounds.
//
// Not product code. It checks design claims of CORE-04 (see the ExecPlan
// docs/exec-plans/active/CORE-04-trajectory-events-prediction.md):
//
//  1. A trajectory that exposes only its state at an instant plus three conservative numbers per
//     interval (nearest and farthest distance from its central body, and a bound on acceleration
//     other than the central body's point-mass gravity) lets one generic search find every
//     threshold crossing at 1 microsecond resolution, at a cost that grows with the number of
//     events rather than with the span, in agreement with brute-force sampling. The search encloses
//     a relative position over [a, b] by the segment p(m) + v(m) tau, |tau| <= h, widened by
//     A h^2 / 2, where m is the midpoint, h the largest distance from m to an end and A a bound on
//     the relative acceleration.
//  2. Exposing the central body's mu with those numbers allows a gravity-gradient ("tidal") bound
//     on the relative acceleration of two objects about the same body, which matters for craft
//     flying close together.
//  3. Closest approach is well posed as a bounded minimum over a window, while a root search on
//     r.v (apsides) is ill posed for near-circular paths: it needs a model-specific definition.
//  4. (implementation) The same search covers a CORE-06 powered arc and pairs about different
//     bodies, and many objects at once.
//  5. (implementation) Computed states jitter by rounding. An exclusion test without a margin
//     above that jitter can miss a slow crossing altogether. With one, every sign change is found
//     however the span is split.
//
// Run from the repository root (Java 21; compiles core into a scratch directory):
//   javac -d "$TMPDIR/core04/classes" $(find core/src/main/java -name '*.java')
//   java -cp "$TMPDIR/core04/classes" prototypes/CORE-04/EventSearchSpike.java

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.LongToDoubleFunction;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

public class EventSearchSpike {
    static final double MU = 3.986004418e14;
    static final double R_EARTH = 6_371_000;
    static final KeplerPropagator K = new KeplerPropagator();
    static final long S = 1_000_000L; // microseconds per second
    static final long BUDGET = 2_000_000; // provider calls per search
    static long evaluations;

    static final class OverBudget extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    static void count() {
        if (++evaluations > BUDGET) throw new OverBudget();
    }

    /** A coasting Kepler arc anchored at time 0 (micros). Stands in for the trajectory contract. */
    record Coast(StateVector anchor, double mu) {
        Coast(StateVector anchor) {
            this(anchor, MU);
        }

        StateVector at(long t) {
            count();
            if (t == 0) return anchor;
            return ((PropagationResult.Success) K.propagate(anchor, mu, t / 1e6)).state();
        }

        /** {rMin, rMax, aOtherMax} over [a, b], inflated by 1e-9 relative. */
        double[] bound(long a, long b) {
            StateVector s = at(a);
            count();
            PropagationResult.Success span =
                    (PropagationResult.Success) K.propagate(s, mu, (b - a) / 1e6);
            double ra = s.position().norm();
            double rb = span.state().position().norm();
            double rMin = span.diagnostics().minimumDistanceInSpan();
            double v2 = s.velocity().dot(s.velocity());
            double energy = v2 / 2 - mu / ra;
            double rMax = Math.max(ra, rb); // open conic: distance has a single minimum
            if (energy < 0) {
                double h = s.position().cross(s.velocity()).norm();
                double sma = -mu / (2 * energy);
                double e = Math.sqrt(Math.max(0, 1 - h * h / (mu * sma)));
                rMax = Math.max(rMax, sma * (1 + e)); // apoapsis: valid, not tight
            }
            double k = 1e-9;
            return new double[] {rMin * (1 - k), rMax * (1 + k), 0.0};
        }
    }

    // ---- crossings: every integer instant t at which g has a different sign from t - 1 ----

    interface Excluder { boolean noRoot(long a, long b); }

    static void search(long a, long b, LongToDoubleFunction g, Excluder ex, List<Long> out) {
        if (ex.noRoot(a, b)) return;
        if (b - a == 1) {
            if (Math.signum(g.applyAsDouble(a)) != Math.signum(g.applyAsDouble(b))) out.add(b);
            return;
        }
        long m = a + (b - a) / 2;
        search(a, m, g, ex, out);
        search(m, b, g, ex, out);
    }

    /** Largest distance in seconds from the integer midpoint of [a, b] to either end. */
    static double half(long a, long b) {
        long m = a + (b - a) / 2;
        return Math.max(m - a, b - m) / 1e6;
    }

    /**
     * Bounds on |p(t)| for t in [m - h, m + h], given p and its rate at m and a bound A on its
     * second derivative: the segment p + v tau, widened by A h^2 / 2.
     */
    static double[] enclose(Vector3 p, Vector3 v, double h, double accel) {
        double vv = v.dot(v);
        double tau = vv == 0 ? 0 : Math.max(-h, Math.min(h, -p.dot(v) / vv));
        double near = p.plus(v.scale(tau)).norm();
        double far = Math.max(p.plus(v.scale(h)).norm(), p.minus(v.scale(h)).norm());
        double widen = 0.5 * accel * h * h;
        return new double[] {Math.max(0, near - widen), far + widen};
    }

    /** Bounds on the distance between two coasts over [a, b]. */
    static double[] pairEnclosure(Coast c1, Coast c2, long a, long b, boolean tidal) {
        long m = a + (b - a) / 2;
        double h = half(a, b);
        double[] b1 = c1.bound(a, b), b2 = c2.bound(a, b);
        StateVector s1 = c1.at(m), s2 = c2.at(m);
        Vector3 dp = s1.position().minus(s2.position());
        Vector3 dv = s1.velocity().minus(s2.velocity());
        double aSum = MU / (b1[0] * b1[0]) + MU / (b2[0] * b2[0]) + b1[2] + b2[2];
        double aRel = aSum;
        if (tidal) {
            // Both feel the same centre's point-mass gravity, whose gradient has norm 2 mu / r^3;
            // the chord between them stays at least rho from the centre.
            double dMax = enclose(dp, dv, h, aSum)[1];
            double rLow = Math.min(b1[0], b2[0]);
            double rho2 = rLow * rLow - dMax * dMax / 4;
            if (rho2 > 0) {
                double rho = Math.sqrt(rho2);
                aRel = Math.min(aSum, 2 * MU * dMax / (rho * rho * rho) + b1[2] + b2[2]);
            }
        }
        return enclose(dp, dv, h, aRel);
    }

    /** Broad phase: the two shells [rMin, rMax] cannot come within d of each other on [a, b]. */
    static boolean shellsApart(Coast c1, Coast c2, long a, long b, double d) {
        double[] b1 = c1.bound(a, b), b2 = c2.bound(a, b);
        return b1[0] > b2[1] + d || b2[0] > b1[1] + d;
    }

    static double distance(Coast c1, Coast c2, long t) {
        return c1.at(t).position().minus(c2.at(t).position()).norm();
    }

    static List<Long> rangeCrossings(Coast c1, Coast c2, double d, long span, boolean tidal) {
        Excluder ex = (a, b) -> {
            if (shellsApart(c1, c2, a, b, d)) return true;
            double[] e = pairEnclosure(c1, c2, a, b, tidal);
            return e[0] > d || e[1] < d;
        };
        List<Long> out = new ArrayList<>();
        search(0, span, t -> distance(c1, c2, t) - d, ex, out);
        return out;
    }

    /** Closest approach over [a, b] by branch and bound, to eps metres: {time, distance}. */
    static double[] closest(Coast c1, Coast c2, long a, long b, double eps) {
        double[] best = {a, distance(c1, c2, a)};
        double atEnd = distance(c1, c2, b);
        if (atEnd < best[1]) best = new double[] {b, atEnd};
        minimise(c1, c2, a, b, eps, best);
        return best;
    }

    static void minimise(Coast c1, Coast c2, long a, long b, double eps, double[] best) {
        long m = a + (b - a) / 2;
        double dm = distance(c1, c2, m);
        if (dm < best[1]) {
            best[0] = m;
            best[1] = dm;
        }
        if (b - a <= 2 || pairEnclosure(c1, c2, a, b, true)[0] >= best[1] - eps) return;
        minimise(c1, c2, a, m, eps, best);
        minimise(c1, c2, m, b, eps, best);
    }

    static List<Long> radiusCrossings(Coast c, double radius, long span) {
        Excluder ex = (a, b) -> {
            double[] bd = c.bound(a, b);
            if (bd[0] > radius || bd[1] < radius) return true;
            StateVector s = c.at(a + (b - a) / 2);
            double[] e = enclose(s.position(), s.velocity(), half(a, b), MU / (bd[0] * bd[0]) + bd[2]);
            return e[0] > radius || e[1] < radius;
        };
        List<Long> out = new ArrayList<>();
        search(0, span, t -> c.at(t).position().norm() - radius, ex, out);
        return out;
    }

    /** Apsides as roots of r.v, with |d(r.v)/dt| = |v^2 + r.a| <= vMax^2 + mu/rMin + rMax*aOther. */
    static List<Long> apsides(Coast c, long span) {
        LongToDoubleFunction g = t -> {
            StateVector s = c.at(t);
            return s.position().dot(s.velocity());
        };
        Excluder ex = (a, b) -> {
            double[] bd = c.bound(a, b);
            double h = half(a, b);
            StateVector s = c.at(a + (b - a) / 2);
            double vMax = s.velocity().norm() + (MU / (bd[0] * bd[0]) + bd[2]) * h;
            double lip = vMax * vMax + MU / bd[0] + bd[1] * bd[2];
            return Math.abs(s.position().dot(s.velocity())) > lip * h;
        };
        List<Long> out = new ArrayList<>();
        search(0, span, g, ex, out);
        return out;
    }

    static List<Long> brute(LongToDoubleFunction g, long span, long step) {
        List<Long> out = new ArrayList<>();
        double prev = g.applyAsDouble(0);
        for (long t = step; t <= span; t += step) {
            double cur = g.applyAsDouble(t);
            if (Math.signum(cur) != Math.signum(prev)) out.add(t);
            prev = cur;
        }
        return out;
    }

    static StateVector circular(double alt, double inclDeg, double phase) {
        double r = R_EARTH + alt, v = Math.sqrt(MU / r), i = Math.toRadians(inclDeg);
        return new StateVector(
                new Vector3(r * Math.cos(phase), r * Math.sin(phase) * Math.cos(i),
                        r * Math.sin(phase) * Math.sin(i)),
                new Vector3(-v * Math.sin(phase), v * Math.cos(phase) * Math.cos(i),
                        v * Math.cos(phase) * Math.sin(i)));
    }

    static StateVector back(StateVector s, double seconds) {
        return ((PropagationResult.Success) K.propagate(s, MU, -seconds)).state();
    }

    interface Search { List<Long> run(); }

    static void crossings(String name, Search search, LongToDoubleFunction g, long span) {
        crossings(name, search, g, span, 50_000); // brute force samples every game tick (0.05 s)
    }

    static void crossings(String name, Search search, LongToDoubleFunction g, long span, long step) {
        evaluations = 0;
        long t0 = System.nanoTime();
        List<Long> found;
        try {
            found = search.run();
        } catch (OverBudget over) {
            System.out.printf("%-40s over budget (%d provider calls): no result%n", name, BUDGET);
            return;
        }
        long nanos = System.nanoTime() - t0;
        long calls = evaluations;
        evaluations = Long.MIN_VALUE; // brute force is not budgeted
        List<Long> b = brute(g, span, step);
        boolean agree = found.size() == b.size();
        for (int i = 0; agree && i < found.size(); i++) {
            agree = Math.abs(found.get(i) - b.get(i)) < step;
        }
        System.out.printf("%-40s %3d events  %8d calls  %8.1f ms  %s sampling %3d  %s%n",
                name, found.size(), calls, nanos / 1e6, step == 50_000 ? "tick" : "1 s",
                b.size(), agree ? "agree" : "DISAGREE");
        if (!agree || found.size() <= 4) {
            System.out.println("    at (s): " + found.stream().map(t -> String.format("%.6f", t / 1e6)).toList());
        }
    }

    // ---- implementation cases (S5 onwards) ----

    /**
     * Crossings in (ends[0], ends[last]], searching each piece (ends[i], ends[i+1]] on its own. The
     * ends are segment boundaries, or wherever a caller happened to split the span.
     */
    static List<Long> split(long[] ends, LongToDoubleFunction g, Excluder ex) {
        List<Long> out = new ArrayList<>();
        for (int i = 0; i + 1 < ends.length; i++) {
            if (ends[i + 1] > ends[i]) search(ends[i], ends[i + 1], g, ex, out);
        }
        return out;
    }

    static Excluder range(Coast c1, Coast c2, double d, double margin) {
        return (a, b) -> {
            if (shellsApart(c1, c2, a, b, d + margin)) return true;
            double[] e = pairEnclosure(c1, c2, a, b, true);
            return e[0] > d + margin || e[1] < d - margin;
        };
    }

    static long[] uniform(long span, int n) {
        long[] ends = new long[n + 1];
        for (int i = 0; i <= n; i++) ends[i] = span / n * i;
        ends[n] = span;
        return ends;
    }

    static long[] random(long span, int n, long seed) {
        Random r = new Random(seed);
        long[] ends = new long[n + 1];
        for (int i = 1; i < n; i++) ends[i] = r.nextLong(span);
        ends[n] = span;
        java.util.Arrays.sort(ends);
        return ends;
    }

    // S5: a CORE-06 powered arc. Distances come from the state at the midpoint: with the path no
    // lower than half its midpoint distance (checked, else no bound), gravity there is at most
    // mu / rLow^2, so it moves at most |v| h + A h^2 / 2 from the midpoint.
    static void powered() {
        double r = R_EARTH + 200e3, v = Math.sqrt(MU / r);
        Propulsion engine = new Propulsion(2_000, 3_000, 1_000);
        FlightState start = new FlightState(0,
                new StateVector(new Vector3(r, 0, 0), new Vector3(0, v, 0)), 200);
        Burn burn = new Burn(10 * S, 400 * S, 1.0, new Vector3(0, -1, 0), Vector3.ZERO);
        FlightPath path = new FlightPath(MU, engine, start, List.of(burn));
        long empty = path.propellantExhaustedAt().orElseThrow();
        long[] segments = {0, burn.start(), empty, burn.end(), 3_000 * S};
        LongToDoubleFunction radius = t -> {
            count();
            return ((FlightResult.Success) path.at(t)).state().state().position().norm();
        };
        String[] names = {"199.9 km (during burn)", "100 km", "surface contact"};
        double[] altitudes = {199_900, 100_000, 0};
        for (int i = 0; i < altitudes.length; i++) {
            double top = R_EARTH + altitudes[i];
            Excluder ex = (a, b) -> {
                long m = a + (b - a) / 2;
                double h = half(a, b);
                count();
                StateVector s = ((FlightResult.Success) path.at(m)).state().state();
                double thrust = a >= burn.start() && b <= empty ? 2_000 / 1_000.0 : 0;
                double rm = s.position().norm(), rLow = rm / 2;
                double reach = s.velocity().norm() * h + 0.5 * (MU / (rLow * rLow) + thrust) * h * h;
                double rMin = rm - reach;
                if (rMin < rLow) return false; // no bound over so long an interval: halve it
                if (rMin > top || rm + reach < top) return true;
                double[] e = enclose(s.position(), s.velocity(), h, MU / (rMin * rMin) + thrust);
                return e[0] > top || e[1] < top;
            };
            crossings("S5 powered arc, " + names[i],
                    () -> split(segments, t -> radius.applyAsDouble(t) - top, ex),
                    t -> radius.applyAsDouble(t) - top, 3_000 * S);
        }
        System.out.printf("    exhaustion at %.6f s, inside the burn [10, 400) s%n", empty / 1e6);
    }

    // S6: pairs about different bodies, compared in Earth's frame.
    static final BodyCatalog BODIES = new BodyCatalog();

    interface Subject {
        StateVector at(long t);

        /** A bound on acceleration in the comparison frame over [a, b]. */
        double accel(long a, long b);
    }

    static Subject about(Coast c) {
        return new Subject() {
            public StateVector at(long t) {
                return c.at(t);
            }

            public double accel(long a, long b) {
                double r = c.bound(a, b)[0];
                return c.mu() / (r * r);
            }
        };
    }

    /** A coast about a moving body: add the body's state and both accelerations (CORE-02 s. 3). */
    static Subject about(Coast c, Coast body) {
        return new Subject() {
            public StateVector at(long t) {
                StateVector s = c.at(t), b = body.at(t);
                return new StateVector(s.position().plus(b.position()), s.velocity().plus(b.velocity()));
            }

            public double accel(long a, long b) {
                return about(c).accel(a, b) + about(body).accel(a, b);
            }
        };
    }

    static List<Long> separation(Subject p, Subject q, double d, long span) {
        Excluder ex = (a, b) -> {
            long m = a + (b - a) / 2;
            StateVector s = p.at(m), u = q.at(m);
            double[] e = enclose(s.position().minus(u.position()), s.velocity().minus(u.velocity()),
                    half(a, b), p.accel(a, b) + q.accel(a, b));
            return e[0] > d || e[1] < d;
        };
        return split(new long[] {0, span},
                t -> p.at(t).position().minus(q.at(t).position()).norm() - d, ex);
    }

    static void separationCase(String name, Subject p, Subject q, double d, long span) {
        crossings(name, () -> separation(p, q, d, span),
                t -> p.at(t).position().minus(q.at(t).position()).norm() - d, span, S);
    }

    /** A craft about Earth whose apogee, at time T, is at the Moon's position plus an offset. */
    static Coast toTheMoon(double offset, long arrival) {
        double mu = BODIES.body(BodyCatalog.EARTH).mu();
        StateVector moon = BODIES.state(BodyCatalog.MOON, arrival);
        Vector3 pole = moon.position().cross(moon.velocity());
        Vector3 aim = moon.position().plus(pole.scale(offset / pole.norm()));
        double ra = aim.norm(), a = (7_000e3 + ra) / 2;
        Vector3 along = pole.cross(aim);
        StateVector apogee = new StateVector(aim,
                along.scale(Math.sqrt(mu * (2 / ra - 1 / a)) / along.norm()));
        return new Coast(((PropagationResult.Success) K.propagate(apogee, mu, -arrival / 1e6)).state(), mu);
    }

    static void crossBody() {
        long arrival = 432_000 * S, span = 864_000 * S;
        double mu = BODIES.body(BodyCatalog.EARTH).mu();
        Coast moon = new Coast(BODIES.state(BodyCatalog.MOON, 0), mu);
        double muMoon = BODIES.body(BodyCatalog.MOON).mu();
        double surface = BODIES.body(BodyCatalog.MOON).radius() + 5;
        separationCase("S6 Earth craft, Moon, 66,000 km range", about(toTheMoon(20_000e3, arrival)),
                about(moon), 66_000e3, span);
        separationCase("S6 Earth craft hits the Moon", about(toTheMoon(0, arrival)), about(moon),
                surface, span);
        double low = 1_737_400 + 100e3;
        Coast lunar = new Coast(new StateVector(new Vector3(low, 0, 0),
                new Vector3(0, Math.sqrt(muMoon / low), 0)), muMoon);
        separationCase("S6 lunar craft, Earth craft, 8,000 km", about(lunar, moon),
                about(toTheMoon(5_000e3, arrival)), 8_000e3, span);
    }

    // S7, S8: the answer must not depend on how the span is split.
    static void partitions(Coast c1, Coast c2) {
        long day = 86_400 * S;
        LongToDoubleFunction g = t -> distance(c1, c2, t) - 2000;
        List<Long> whole = split(new long[] {0, day}, g, range(c1, c2, 2000, 0));
        for (long[] ends : new long[][] {uniform(day, 24), random(day, 1000, 1)}) {
            List<Long> parts = split(ends, g, range(c1, c2, 2000, 0));
            System.out.printf("%-40s %3d events  %s as one span%n",
                    "S7 S1 day in " + (ends.length - 1) + " spans", parts.size(),
                    parts.equals(whole) ? "identical" : "DIFFERENT");
        }
        for (long shift : new long[] {1, 3}) {
            Coast d1 = new Coast(back(c1.anchor(), shift / 1e6)), d2 = new Coast(back(c2.anchor(), shift / 1e6));
            List<Long> moved = split(new long[] {0, day}, t -> distance(d1, d2, t) - 2000,
                    range(d1, d2, 2000, 0));
            boolean exact = moved.size() == whole.size();
            long worst = 0;
            for (int i = 0; exact && i < moved.size(); i++) {
                worst = Math.max(worst, Math.abs(moved.get(i) - whole.get(i) - shift));
            }
            System.out.printf("%-40s %3d events  moved by the shift to within %d us%n",
                    "S8 anchors shifted " + shift + " us", moved.size(), worst);
        }
    }

    /** Two craft 1 cm apart in altitude: they drift across 2 km at 17 micrometres a second. */
    static void slowCrossing() {
        double r = R_EARTH + 400e3;
        Coast a = new Coast(circular(400e3, 30, 0));
        Coast b = new Coast(circular(400e3 + 0.01, 30, 2000.01 / r));
        long span = 1_200 * S;
        LongToDoubleFunction g = t -> distance(a, b, t) - 2000;
        evaluations = Long.MIN_VALUE;
        long lo = 0, hi = span;
        while (hi - lo > 1) {
            long m = lo + (hi - lo) / 2;
            if (g.applyAsDouble(m) > 0) lo = m;
            else hi = m;
        }
        // Ground truth: every integer instant near the crossing.
        long first = hi - 200_000;
        List<Long> truth = brute(t -> g.applyAsDouble(first + t), 400_000, 1)
                .stream().map(t -> first + t).toList();
        System.out.printf("%-40s %3d sign changes over %d us (every microsecond)%n",
                "S9 slow crossing near " + hi / S + " s", truth.size(),
                truth.get(truth.size() - 1) - truth.get(0));
        // Span ends inside and outside the jitter band.
        List<long[]> splits = new ArrayList<>();
        splits.add(new long[] {0, span});
        for (long k = 0; k < 8; k++) splits.add(new long[] {0, truth.get(0) + 1 + 23 * k, span});
        splits.add(random(span, 1000, 2));
        for (double margin : new double[] {0, 1e-7}) {
            java.util.Set<List<Long>> answers = new java.util.HashSet<>();
            int fewest = Integer.MAX_VALUE, most = 0;
            long calls = 0;
            for (long[] ends : splits) {
                evaluations = Long.MIN_VALUE;
                List<Long> got = split(ends, g, range(a, b, 2000, margin));
                if (calls == 0) calls = evaluations - Long.MIN_VALUE;
                answers.add(got);
                fewest = Math.min(fewest, got.size());
                most = Math.max(most, got.size());
            }
            System.out.printf("%-40s %d answer(s) in %d splits, %d to %d events, %s, %d calls%n",
                    "S9 search with margin " + margin + " m", answers.size(), splits.size(), fewest, most,
                    answers.size() == 1 && answers.iterator().next().equals(truth)
                            ? "= truth" : "NOT the truth", calls);
        }
    }

    /** The largest second difference of a distance over 100,000 consecutive microseconds. */
    static void jitter(String name, LongToDoubleFunction g, long from) {
        evaluations = Long.MIN_VALUE;
        double before = g.applyAsDouble(from - 1), here = g.applyAsDouble(from), worst = 0;
        for (long t = from; t < from + 100_000; t++) {
            double after = g.applyAsDouble(t + 1);
            worst = Math.max(worst, Math.abs(after - 2 * here + before));
            before = here;
            here = after;
        }
        System.out.printf("%-40s %.1e m%n", name, worst);
    }

    static void jitters() {
        Coast low = new Coast(circular(400e3, 30, 0));
        Coast far = new Coast(circular(384_400e3 - R_EARTH, 5, 0));
        jitter("S9 jitter of |r|, 400 km, after 10 min", t -> low.at(t).position().norm(), 600 * S);
        jitter("S9 jitter of |r|, 400 km, after 30 days", t -> low.at(t).position().norm(),
                30 * 86_400 * S);
        jitter("S9 jitter of |r|, lunar distance, 5 days", t -> far.at(t).position().norm(),
                5 * 86_400 * S);
    }

    static StateVector rotate(StateVector s, double node, double incl, double arg) {
        java.util.function.UnaryOperator<Vector3> turn = p -> {
            double x = p.x() * Math.cos(arg) - p.y() * Math.sin(arg);
            double y = p.x() * Math.sin(arg) + p.y() * Math.cos(arg);
            double y2 = y * Math.cos(incl), z = y * Math.sin(incl);
            return new Vector3(x * Math.cos(node) - y2 * Math.sin(node),
                    x * Math.sin(node) + y2 * Math.cos(node), z);
        };
        return new StateVector(turn.apply(s.position()), turn.apply(s.velocity()));
    }

    // S10: fifty craft between 300 and 2,000 km, all pairs, one day, 2 km range.
    static void manyObjects() {
        Random random = new Random(3);
        List<Coast> crafts = new ArrayList<>();
        List<double[]> shells = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            double p = R_EARTH + 300e3 + random.nextDouble() * 1_700e3;
            double q = i % 2 == 0 ? p : R_EARTH + 300e3 + random.nextDouble() * 1_700e3;
            double rp = Math.min(p, q), ra = Math.max(p, q);
            StateVector peri = new StateVector(new Vector3(rp, 0, 0),
                    new Vector3(0, Math.sqrt(MU * (2 / rp - 2 / (rp + ra))), 0));
            StateVector s = rotate(peri, 2 * Math.PI * random.nextDouble(),
                    Math.acos(1 - 2 * random.nextDouble()), 2 * Math.PI * random.nextDouble());
            crafts.add(new Coast(back(s, 6_000 * random.nextDouble())));
            shells.add(new double[] {rp, ra});
        }
        long day = 86_400 * S;
        for (boolean prefilter : new boolean[] {true, false}) {
            evaluations = Long.MIN_VALUE;
            long before = evaluations, t0 = System.nanoTime();
            int searched = 0, events = 0;
            for (int i = 0; i < crafts.size(); i++) {
                for (int j = i + 1; j < crafts.size(); j++) {
                    Coast a = crafts.get(i), b = crafts.get(j);
                    if (prefilter && (shells.get(i)[0] > shells.get(j)[1] + 2000
                            || shells.get(j)[0] > shells.get(i)[1] + 2000)) {
                        continue;
                    }
                    searched++;
                    Excluder ex = prefilter ? range(a, b, 2000, 0) : (x, y) -> {
                        double[] e = pairEnclosure(a, b, x, y, true);
                        return e[0] > 2000 || e[1] < 2000;
                    };
                    events += split(new long[] {0, day}, t -> distance(a, b, t) - 2000, ex).size();
                }
            }
            System.out.printf("%-40s %4d of 1225 pairs searched, %3d events, %9d calls, %7.1f ms%n",
                    "S10 50 craft, " + (prefilter ? "with" : "without") + " shell test", searched,
                    events, evaluations - before, (System.nanoTime() - t0) / 1e6);
        }
    }

    // S11: the two alternatives the record rejects, measured.
    static void rejected(Coast c1, Coast c2, Coast eccentric) {
        long day = 86_400 * S;
        evaluations = Long.MIN_VALUE;
        System.out.printf("%-40s %3d events (6 exist)%n", "S11 S1 sampled once a second",
                brute(t -> distance(c1, c2, t) - 2000, day, S).size());
        // First order: no root if |g(m)| exceeds a top speed times h.
        double top = R_EARTH + 100e3;
        Excluder ex = (a, b) -> {
            double[] bd = eccentric.bound(a, b);
            if (bd[0] > top || bd[1] < top) return true;
            double h = half(a, b);
            StateVector s = eccentric.at(a + (b - a) / 2);
            double speed = s.velocity().norm() + MU / (bd[0] * bd[0]) * h;
            return Math.abs(s.position().norm() - top) > speed * h;
        };
        evaluations = 0;
        try {
            int found = split(new long[] {0, day}, t -> eccentric.at(t).position().norm() - top, ex)
                    .size();
            System.out.printf("%-40s %3d events  %8d calls%n", "S11 first-order (speed) bound, S3",
                    found, evaluations);
        } catch (OverBudget over) {
            System.out.printf("%-40s over budget (%d provider calls)%n", "S11 first-order (speed) bound, S3",
                    BUDGET);
        }
    }

    // S12: what the searches' query patterns cost on a CORE-06 powered path.
    static void poweredCost() {
        double r = R_EARTH + 400e3;
        Propulsion engine = new Propulsion(2_000, 3_000, 1_000);
        FlightState start = new FlightState(0,
                new StateVector(new Vector3(r, 0, 0), new Vector3(0, Math.sqrt(MU / r), 0)), 500);
        Burn burn = new Burn(0, 3_600 * S, 1.0, new Vector3(0, 1, 0), Vector3.ZERO);
        double once = 0, backward = 0, forward = 0;
        for (int repeat = 0; repeat < 5; repeat++) { // the last repetition is printed
            long t0 = System.nanoTime();
            new FlightPath(MU, engine, start, List.of(burn)).at(3_600 * S);
            long t1 = System.nanoTime();
            FlightPath path = new FlightPath(MU, engine, start, List.of(burn));
            path.at(3_600 * S);
            long t2 = System.nanoTime();
            // Bisection towards the start, all inside the thrust: each query is earlier than the last.
            for (long width = 375 * S, k = 0; k < 40; k++, width = width * 7 / 8) path.at(width);
            long t3 = System.nanoTime();
            FlightPath fresh = new FlightPath(MU, engine, start, List.of(burn));
            for (int k = 1; k <= 64; k++) fresh.at(750 * S / 64 * k);
            long t4 = System.nanoTime();
            once = (t1 - t0) / 1e6;
            backward = (t3 - t2) / 1e6;
            forward = (t4 - t3) / 1e6;
        }
        System.out.printf("%-40s from scratch %.2f ms, 40 backward %.2f ms, 64 forward %.2f ms%n",
                "S12 powered queries, 750 s of thrust", once, backward, forward);
    }

    public static void main(String[] args) {
        long day = 86_400 * S;
        // Warm-up, so timings are not dominated by compilation.
        for (int w = 0; w < 3; w++) {
            Coast c = new Coast(circular(400e3, 0, 0));
            radiusCrossings(c, R_EARTH + 400e3 + 1, day);
            evaluations = 0;
        }

        // S1: 400 km equatorial and 400.3 km at 51.6 deg, nearly meeting at t = 30000 s.
        Coast c1 = new Coast(back(circular(400e3, 0, 0), 30_000));
        Coast c2 = new Coast(back(circular(400.3e3, 51.6, 0), 30_000));
        crossings("S1 crossing orbits, 2 km range", () -> rangeCrossings(c1, c2, 2000, day, true),
                t -> distance(c1, c2, t) - 2000, day);
        evaluations = 0;
        double[] ca = closest(c1, c2, 29_990 * S, 30_010 * S, 0.001);
        System.out.printf("%-40s t = %.6f s, d = %.3f m, %d calls%n", "S1 closest approach (20 s window)",
                ca[0] / 1e6, ca[1], evaluations);

        // S2: co-orbiting, 2.05 km along-track, 0.3 m/s radial difference; 2 km range.
        Coast c3 = new Coast(circular(400e3, 30, 0));
        StateVector lead = circular(400e3, 30, 2050 / (R_EARTH + 400e3));
        Vector3 up = lead.position().scale(1 / lead.position().norm());
        Coast c4 = new Coast(new StateVector(lead.position(), lead.velocity().plus(up.scale(0.3))));
        crossings("S2 co-orbiting, 2 km range, tidal", () -> rangeCrossings(c3, c4, 2000, day, true),
                t -> distance(c3, c4, t) - 2000, day);
        crossings("S2 co-orbiting, 2 km range, no tidal", () -> rangeCrossings(c3, c4, 2000, day, false),
                t -> distance(c3, c4, t) - 2000, day);
        evaluations = 0;
        double[] cb = closest(c3, c4, 0, 6000 * S, 0.001);
        System.out.printf("%-40s t = %.6f s, d = %.3f m, %d calls%n", "S2 closest approach (6000 s window)",
                cb[0] / 1e6, cb[1], evaluations);

        // S3: periapsis 90 km, apoapsis 600 km; atmosphere top at 100 km; surface never reached.
        double rp = R_EARTH + 90e3, ra = R_EARTH + 600e3, sma = (rp + ra) / 2;
        Coast c5 = new Coast(new StateVector(new Vector3(rp, 0, 0),
                new Vector3(0, Math.sqrt(MU * (2 / rp - 1 / sma)), 0)));
        crossings("S3 atmosphere top (100 km)", () -> radiusCrossings(c5, R_EARTH + 100e3, day),
                t -> c5.at(t).position().norm() - (R_EARTH + 100e3), day);
        crossings("S3 surface (not reached)", () -> radiusCrossings(c5, R_EARTH, day),
                t -> c5.at(t).position().norm() - R_EARTH, day);
        crossings("S3 apsides as roots of r.v (e = 0.038)", () -> apsides(c5, day), t -> {
            StateVector s = c5.at(t);
            return s.position().dot(s.velocity());
        }, day);

        // S4: apsides as roots of r.v for nearly and exactly circular paths.
        StateVector nc = circular(400e3, 10, 0);
        Coast c6 = new Coast(new StateVector(nc.position(), nc.velocity().scale(1 + 0.5e-6)));
        crossings("S4 apsides as roots of r.v (e = 1e-6)", () -> apsides(c6, day), t -> {
            StateVector s = c6.at(t);
            return s.position().dot(s.velocity());
        }, day);
        Coast c7 = new Coast(circular(400e3, 10, 0));
        crossings("S4 apsides as roots of r.v (e = 0)", () -> apsides(c7, day), t -> {
            StateVector s = c7.at(t);
            return s.position().dot(s.velocity());
        }, day);

        powered();
        crossBody();
        partitions(c1, c2);
        slowCrossing();
        jitters();
        manyObjects();
        rejected(c1, c2, c5);
        poweredCost();
    }
}
