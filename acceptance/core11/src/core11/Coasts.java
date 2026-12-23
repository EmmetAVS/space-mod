package core11;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;
import spacemod.orbit.PropagationResult;

/** Coasting cases, the two coast paths of R3 and the instants at which to look. */
final class Coasts {
    private Coasts() {}

    /** -Dcore11.ideal=true swaps in the rounded reference, to validate the suite's own tests. */
    static final boolean IDEAL = Boolean.getBoolean("core11.ideal");

    record Coast(String id, C.Body body, double[] state, long horizon) {
        C.Elements elements() {
            return C.elements(C.pos(state), C.vel(state), body.mu());
        }

        String describe() {
            return String.format("%s mu=%s r0=(%s,%s,%s) v0=(%s,%s,%s)", id, body.mu(), state[0], state[1],
                state[2], state[3], state[4], state[5]);
        }
    }

    static Smooth.Path propagatePath(Coast c) {
        if (IDEAL) {
            return t -> t < 0 ? null : Ref.at(C.pos(c.state), C.vel(c.state), c.body.mu(), t).doubles();
        }
        var from = C.state(C.pos(c.state), C.vel(c.state));
        return t -> {
            if (t < 0) {
                return null;
            }
            if (ExactPropagation.propagate(from, c.body.mu(), t) instanceof PropagationResult.Success s
                    && s.diagnostics().accuracyGuaranteed()) {
                return C.six(s.state());
            }
            return null;
        };
    }

    static Smooth.Path hopPath(Coast c, long anchorTime) {
        var anchor = new AstroState(c.body.id(), anchorTime, C.state(C.pos(c.state), C.vel(c.state)));
        if (IDEAL) {
            return new IdealHop(c, anchorTime);
        }
        return t -> {
            if (t < anchorTime) {
                return null;
            }
            if (HopCoast.stateAt(anchor, c.body.mu(), t) instanceof CoastResult.Success s && s.accuracyGuaranteed()) {
                return C.six(s.state().state());
            }
            return null;
        };
    }

    private static final class IdealHop implements Smooth.Path {
        private final Coast c;
        private final long anchorTime;
        private final List<double[]> anchors = new ArrayList<>();

        IdealHop(Coast c, long anchorTime) {
            this.c = c;
            this.anchorTime = anchorTime;
            anchors.add(c.state);
        }

        @Override
        public double[] at(long t) {
            long span = t - anchorTime;
            if (span < 0) {
                return null;
            }
            int hop = span == 0 ? 0 : Math.toIntExact((span - 1) / C.HOP);
            while (anchors.size() <= hop) {
                double[] a = anchors.get(anchors.size() - 1);
                anchors.add(Ref.at(C.pos(a), C.vel(a), c.body.mu(), C.HOP).doubles());
            }
            double[] a = anchors.get(hop);
            return Ref.at(C.pos(a), C.vel(a), c.body.mu(), span - hop * C.HOP).doubles();
        }
    }

    // Case construction.

    /** A coast that starts {@code before} seconds ahead of periapsis. */
    private static Coast ahead(Random g, String id, C.Body body, double q, double e, double before, long horizon) {
        double[] peri = C.periapsisState(g, body.mu(), q, e);
        double[] from = before == 0 ? peri : C.move(peri, body.mu(), -before);
        return new Coast(id, body, from, horizon);
    }

    /** Starting anywhere on the orbit: {@code frac} of a period, or of the horizon, before periapsis. */
    private static Coast random(Random g, String id, C.Body body, double q, double e, long horizon) {
        double[] peri = C.periapsisState(g, body.mu(), q, e);
        double period = C.elements(C.pos(peri), C.vel(peri), body.mu()).period();
        double scale = Math.min(period, horizon / 1e6);
        double before = (g.nextDouble() * 1.2 - 0.2) * scale;
        double[] from = C.move(peri, body.mu(), -before);
        return new Coast(id, body, from, horizon);
    }

    private static List<Coast> shapes(Random g, String name, C.Body body, double qLow, double qHigh,
            int perShape, double... eccentricities) {
        List<Coast> out = new ArrayList<>();
        for (double e : eccentricities) {
            for (int i = 0; i < perShape; i++) {
                double q = C.logUniform(g, qLow, qHigh);
                long horizon = switch (i % 3) {
                    case 0 -> C.HOP;
                    case 1 -> C.logMicros(g, 600 * C.S, C.DAY);
                    default -> C.logMicros(g, C.DAY, C.HOP);
                };
                out.add(random(g, name + "-e" + e + "-" + i, body, q, e, horizon));
            }
        }
        return out;
    }

    static List<Coast> low() {
        Random g = C.rng("low");
        List<Coast> out = shapes(g, "low", C.EARTH_BODY, C.R_EARTH + 160_000, C.R_EARTH + 2_000_000, 5,
            0, 1e-7, 0.001, 0.02);
        out.addAll(shapes(g, "geo", C.EARTH_BODY, 4.2e7, 4.3e7, 3, 0, 0.0005));
        return out;
    }

    static List<Coast> eccentric() {
        Random g = C.rng("eccentric");
        return shapes(g, "eccentric", C.EARTH_BODY, C.R_EARTH * 0.6, C.R_EARTH * 3, 4, 0.3, 0.5, 0.75, 0.9, 0.99);
    }

    static List<Coast> nearParabolic() {
        Random g = C.rng("near-parabolic");
        List<Coast> out = shapes(g, "nearparabolic", C.EARTH_BODY, C.R_EARTH * 0.6, C.R_EARTH * 5, 4,
            0.999, 1 - 1e-6, 1 - 1e-12, 1.0, 1 + 1e-12, 1 + 1e-6, 1.001);
        // Exactly parabolic in doubles: v^2 r = 2 mu.
        double mu = C.EARTH;
        out.add(new Coast("exact-parabola", C.EARTH_BODY,
            new double[] {7e6, 0, 0, 0, Math.sqrt(2 * mu / 7e6), 0}, C.HOP));
        return out;
    }

    static List<Coast> hyperbolic() {
        Random g = C.rng("hyperbolic");
        return shapes(g, "hyperbolic", C.EARTH_BODY, C.R_EARTH * 0.6, C.R_EARTH * 5, 4, 1.1, 1.5, 2, 4, 9.9);
    }

    static List<Coast> lunar() {
        Random g = C.rng("lunar");
        List<Coast> out = shapes(g, "lunar", C.MOON_BODY, C.R_MOON * 0.6, C.R_MOON * 4, 4,
            0, 0.001, 0.5, 0.9, 0.999, 1.0, 1.5, 5);
        out.addAll(shapes(g, "llo", C.MOON_BODY, C.R_MOON + 15_000, C.R_MOON + 200_000, 4, 0, 0.01));
        return out;
    }

    static List<Coast> heliocentric() {
        Random g = C.rng("heliocentric");
        List<Coast> out = shapes(g, "helio", C.SUN_BODY, 5e10, 8e11, 3, 0, 0.0167, 0.5, 0.9, 1.0, 2, 9);
        out.addAll(shapes(g, "sungrazer", C.SUN_BODY, C.R_SUN * 0.6, C.R_SUN * 10, 3, 0.9, 0.999, 1 - 1e-6, 1.0, 1.2));
        return out;
    }

    /** Falls and returns from 2 to 1000 times the periapsis distance, inbound and past periapsis. */
    static List<Coast> farReturns() {
        Random g = C.rng("far");
        List<Coast> out = new ArrayList<>();
        C.Body[] bodies = {C.EARTH_BODY, C.MOON_BODY, C.SUN_BODY};
        for (C.Body body : bodies) {
            double[] ratios = {2, 3.2, 3.4, 3.9, 4.1, 5, 8, 16, 30, 60, 100, 200, 400, 700, 1000};
            for (int i = 0; i < ratios.length; i++) {
                for (int kind = 0; kind < 3; kind++) {
                    double ratio = ratios[i];
                    Coast made = null;
                    for (int attempt = 0; attempt < 40 && made == null; attempt++) {
                        double q = C.logUniform(g, body.radius() * 0.3, body.radius() * (ratio > 100 ? 1.0 : 3));
                        if (q * ratio < body.radius()) {
                            continue;
                        }
                        double minE = (ratio - 1) / (ratio + 1);
                        double e = switch (kind) {
                            case 0 -> minE + (1 - minE) * (0.05 + 0.9 * g.nextDouble());
                            case 1 -> 1 + (g.nextDouble() - 0.5) * 1e-4;
                            default -> 1 + C.logUniform(g, 1e-2, 8);
                        };
                        double[] peri = C.periapsisState(g, body.mu(), q, e);
                        double tau = C.timeToRadius(peri, body.mu(), ratio * q);
                        if (Double.isFinite(tau) && tau < C.HOP / 1e6) {
                            long horizon = Math.min(C.HOP, Math.max(1000, (long) (2.2e6 * tau)));
                            made = new Coast(body.id() + "-ratio" + ratio + "-" + kind, body,
                                C.move(peri, body.mu(), -tau), horizon);
                        }
                    }
                    if (made != null) {
                        out.add(made);
                    }
                }
            }
        }
        return out;
    }

    /** Steep and near-radial falls: periapsis far below half the radius. */
    static List<Coast> steep() {
        Random g = C.rng("steep");
        List<Coast> out = new ArrayList<>();
        for (C.Body body : new C.Body[] {C.EARTH_BODY, C.MOON_BODY, C.SUN_BODY}) {
            for (int i = 0; i < 24; i++) {
                double start = body.radius() * C.logUniform(g, 1.5, 200);
                double q = body.radius() * C.logUniform(g, 2e-4, 0.45);
                double e = i % 3 == 0 ? 1 - q / (start * 3) : i % 3 == 1 ? 1 + C.logUniform(g, 1e-9, 1e-2) : 1.0;
                double[] peri = C.periapsisState(g, body.mu(), q, e);
                double tau = C.timeToRadius(peri, body.mu(), start);
                if (Double.isFinite(tau) && tau < C.HOP / 1e6) {
                    out.add(new Coast("steep-" + body.id() + "-" + i, body, C.move(peri, body.mu(), -tau),
                        Math.min(C.HOP, Math.max(1000, (long) (2.2e6 * tau)))));
                }
            }
        }
        return out;
    }

    /** A passage through periapsis, or close to it, placed at and near the end of a hop. */
    static List<Coast> hopArrivals() {
        Random g = C.rng("arrival");
        List<Coast> out = new ArrayList<>();
        double[] offsets = {0, -1e-6, 1e-6, -400, 400, -3000, 3000, -40_000};
        for (C.Body body : new C.Body[] {C.EARTH_BODY, C.MOON_BODY, C.SUN_BODY}) {
            for (int i = 0; i < offsets.length; i++) {
                double q = body.radius() * C.logUniform(g, 0.6, 4);
                double e = i % 2 == 0 ? 1 + C.logUniform(g, 1e-6, 0.5) : 1 - C.logUniform(g, 1e-6, 1e-2);
                out.add(ahead(g, "arrival-" + body.id() + "-" + offsets[i], body, q, e,
                    C.HOP / 1e6 + offsets[i], C.HOP));
            }
        }
        return out;
    }

    static final double[] SPEC_A = {-162686489, -301374050, -164641394, 235.887, 49.847, 27.232};
    static final double[] SPEC_B = {71734671.44971739, 75089920.9430781, 359834904.08529806,
        -39.404231404005685, -33.63943534407223, -153.28877224439154};
    static final double[] SPEC_C = {6771008.8, 0, 0, 0, 6750, 3650};
    static final long T0_A = 372_032_049_091L;
    static final long T0_B = 1_549_993_978_466L;
    static final long T0_C = 2_505_600_000_000L;

    // Instants.

    private static double radiusAt(Coast c, long t) {
        return Ref.at(C.pos(c.state), C.vel(c.state), c.body.mu(), t).radius();
    }

    /**
     * Instants worth a dense scan: first crossings of fractions of the starting distance and of half
     * the radius, periapsis passages, and multiples of half a period.
     */
    static List<Long> interesting(Coast c) {
        TreeSet<Long> out = new TreeSet<>();
        int n = 96;
        long[] ts = new long[n + 1];
        double[] rs = new double[n + 1];
        for (int i = 0; i <= n; i++) {
            ts[i] = (long) ((double) c.horizon / n * i);
            rs[i] = radiusAt(c, ts[i]);
        }
        double start = rs[0];
        double[] levels = {0.05 * start, 0.1 * start, 0.2 * start, 0.25 * start, 0.3 * start, 0.5 * start,
            start, c.body.minDistance()};
        for (double level : levels) {
            int found = 0;
            for (int i = 0; i < n && found < 2; i++) {
                if ((rs[i] - level) * (rs[i + 1] - level) < 0) {
                    long lo = ts[i];
                    long hi = ts[i + 1];
                    boolean above = rs[i] > level;
                    while (hi - lo > 1) {
                        long mid = lo + (hi - lo) / 2;
                        if (radiusAt(c, mid) > level == above) {
                            lo = mid;
                        } else {
                            hi = mid;
                        }
                    }
                    out.add(hi);
                    found++;
                }
            }
        }
        int minima = 0;
        for (int i = 1; i < n && minima < 3; i++) {
            if (rs[i] < rs[i - 1] && rs[i] <= rs[i + 1]) {
                long lo = ts[i - 1];
                long hi = ts[i + 1];
                while (hi - lo > 3) {
                    long third = (hi - lo) / 3;
                    if (radiusAt(c, lo + third) < radiusAt(c, hi - third)) {
                        hi -= third;
                    } else {
                        lo += third;
                    }
                }
                out.add(lo);
                minima++;
            }
        }
        double half = c.elements().period() / 2 * 1e6;
        if (Double.isFinite(half) && half <= c.horizon) {
            long count = (long) (c.horizon / half);
            for (long k : new long[] {1, 2, 3, 4, count / 2, count - 1, count}) {
                if (k >= 1 && k <= count) {
                    out.add((long) (k * half));
                }
            }
        }
        return new ArrayList<>(out);
    }

    /**
     * Instants where the candidate propagator changes its method: its revolution count changes, or
     * its bits start or stop agreeing with the earlier propagator's.
     */
    static List<Long> switches(Coast c) {
        List<Long> out = new ArrayList<>();
        if (IDEAL) {
            return out;
        }
        var from = C.state(C.pos(c.state), C.vel(c.state));
        var old = new core11.earlier.StateVector(
            new core11.earlier.Vector3(c.state[0], c.state[1], c.state[2]),
            new core11.earlier.Vector3(c.state[3], c.state[4], c.state[5]));
        var earlier = new core11.earlier.KeplerPropagator();
        java.util.function.LongPredicate same = t -> C.kepler(from, c.body.mu(), t / 1e6).toString()
            .equals(earlier.propagate(old, c.body.mu(), t / 1e6).toString());
        java.util.function.LongFunction<Long> revolutions = t ->
            C.kepler(from, c.body.mu(), t / 1e6).diagnostics().revolutionsSkipped();
        int n = 64;
        boolean sameBefore = same.test(1);
        long revBefore = revolutions.apply(1);
        long previous = 1;
        int changes = 0;
        for (int i = 1; i <= n && changes < 6; i++) {
            long t = Math.max(2, (long) ((double) c.horizon / n * i));
            boolean sameNow = same.test(t);
            long revNow = revolutions.apply(t);
            if (sameNow != sameBefore) {
                long lo = previous;
                long hi = t;
                while (hi - lo > 1) {
                    long mid = lo + (hi - lo) / 2;
                    if (same.test(mid) == sameBefore) {
                        lo = mid;
                    } else {
                        hi = mid;
                    }
                }
                out.add(hi);
                changes++;
            }
            if (revNow != revBefore) {
                long lo = previous;
                long hi = t;
                while (hi - lo > 1) {
                    long mid = lo + (hi - lo) / 2;
                    if (revolutions.apply(mid) == revBefore) {
                        lo = mid;
                    } else {
                        hi = mid;
                    }
                }
                out.add(hi);
                changes++;
            }
            sameBefore = sameNow;
            revBefore = revNow;
            previous = t;
        }
        return out;
    }

    /** S1 and S2 for the propagate row: scans at the interesting instants, then random samples. */
    static void sweepPropagate(Smooth.Family f, Coast c, Random g, int samples, int halfWindow) {
        Smooth.Path p = propagatePath(c);
        C.Elements el = c.elements();
        double floor = c.body.minDistance();
        List<Long> centres = interesting(c);
        centres.addAll(switches(c));
        for (long centre : centres) {
            long from = Math.max(1, centre - halfWindow);
            Smooth.scan(f, p, from, from + 2L * halfWindow, floor, c.describe());
            double[] ps = p.at(from);
            for (long dt : new long[] {1, 7, 60, centre - from, 2L * halfWindow}) {
                pair(f, p, ps, from, from + Math.max(1, dt), el, c);
            }
            // Pairs that straddle the instant from further out.
            for (long reach : new long[] {10_000, C.S, 100 * C.S}) {
                long s = Math.max(0, centre - reach);
                pair(f, p, p.at(s), s, centre, el, c);
                pair(f, p, p.at(centre), centre, s, el, c);
                pair(f, p, p.at(centre + reach), centre + reach, centre, el, c);
            }
        }
        for (int i = 0; i < samples; i++) {
            long t = i % 2 == 0 ? (long) (g.nextDouble() * c.horizon) : C.logMicros(g, 1, c.horizon);
            if (i % 3 == 0 && !centres.isEmpty()) {
                long centre = centres.get(g.nextInt(centres.size()));
                t = centre + (g.nextBoolean() ? 1 : -1) * C.logMicros(g, 1, 3600 * C.S);
            }
            t = Math.max(1, Math.min(c.horizon, t));
            Smooth.s1(f, p, t, floor, c.describe());
            long reach = i % 4 == 0 ? C.logMicros(g, 1, c.horizon) : C.logMicros(g, 1, 100 * C.S);
            long s = Math.max(0, g.nextBoolean() ? t + reach : t - reach);
            pair(f, p, p.at(s), s, t, el, c);
        }
        // From and to the state itself.
        double[] start = p.at(0);
        for (long dt : new long[] {1, 2, 100, C.S, c.horizon}) {
            pair(f, p, start, 0, dt, el, c);
            pair(f, p, p.at(dt), dt, 0, el, c);
        }
    }

    private static void pair(Smooth.Family f, Smooth.Path p, double[] ps, long s, long t, C.Elements el, Coast c) {
        if (s == t || s < 0 || t < 0) {
            return;
        }
        double[] pt = p.at(t);
        if (ps == null || pt == null) {
            f.skipped++;
            return;
        }
        double m = Smooth.coastDistance(ps, pt, s, t, el);
        // Between the two, a path that dips under R/2 is outside the claim.
        Smooth.s2(f, ps, pt, s, t, m, c.body.mu(), 0, c.body.minDistance(), c::describe);
    }
}
