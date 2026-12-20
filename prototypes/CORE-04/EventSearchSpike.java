// CORE-04 planning spike: interval event search over conservative bounds.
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
//
// Run from the repository root (Java 21; compiles core into a scratch directory):
//   javac -d "$TMPDIR/core04/classes" $(find core/src/main/java -name '*.java')
//   java -cp "$TMPDIR/core04/classes" prototypes/CORE-04/EventSearchSpike.java

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToDoubleFunction;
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

    static final class OverBudget extends RuntimeException {}

    static void count() {
        if (++evaluations > BUDGET) throw new OverBudget();
    }

    /** A coasting Kepler arc anchored at time 0 (micros). Stands in for the trajectory contract. */
    record Coast(StateVector anchor) {
        StateVector at(long t) {
            count();
            if (t == 0) return anchor;
            return ((PropagationResult.Success) K.propagate(anchor, MU, t / 1e6)).state();
        }

        /** {rMin, rMax, aOtherMax} over [a, b], inflated by 1e-9 relative. */
        double[] bound(long a, long b) {
            StateVector s = at(a);
            count();
            PropagationResult.Success span =
                    (PropagationResult.Success) K.propagate(s, MU, (b - a) / 1e6);
            double ra = s.position().norm();
            double rb = span.state().position().norm();
            double rMin = span.diagnostics().minimumDistanceInSpan();
            double v2 = s.velocity().dot(s.velocity());
            double energy = v2 / 2 - MU / ra;
            double rMax = Math.max(ra, rb); // open conic: distance has a single minimum
            if (energy < 0) {
                double h = s.position().cross(s.velocity()).norm();
                double sma = -MU / (2 * energy);
                double e = Math.sqrt(Math.max(0, 1 - h * h / (MU * sma)));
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
        long step = 50_000; // brute force samples every game tick (0.05 s)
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
        System.out.printf("%-40s %3d events  %8d calls  %8.1f ms  tick sampling %3d  %s%n",
                name, found.size(), calls, nanos / 1e6, b.size(), agree ? "agree" : "DISAGREE");
        if (!agree || found.size() <= 4) {
            System.out.println("    at (s): " + found.stream().map(t -> String.format("%.6f", t / 1e6)).toList());
        }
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
    }
}
