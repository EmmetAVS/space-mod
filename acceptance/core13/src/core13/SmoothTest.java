package core13;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-11 R3, S1 and S2, about the catalog bodies. Random instants, many of them around periapsis
 * passages; instants where the candidate starts or stops agreeing with the earlier propagator, as a
 * change of method shows as a jump there; and a search from the least smooth instants for worse
 * ones, because the rounding that breaks S1 shows only on some orbits (CR-2).
 */
class SmoothTest {
    private static final double K_EPS = 2048 * 0x1p-53;

    /** Paths of the engine under test; of the earlier one for {@link SelfCheckTest}. */
    record Path(double[] s, double mu, double nearest, Ref.Conic conic, long periapsis, boolean hops, String engine,
            Watch watch) {
        double[] at(long t) {
            double[] out = watch == null ? compute(t) : watch.call("t=" + t + " us: " + describe(), () -> compute(t));
            return out != null && Orbits.norm(out, 0) >= nearest ? out : null;
        }

        private double[] compute(long t) {
            if (engine.equals("ideal")) {
                return hops || t > 2_592_000_000_000L ? null
                    : Ref.propagate(s, mu, DD.of(t).div(1e6), conic).doubles();
            }
            if (engine.equals("earlier")) {
                var r = core13.earlier.motion.ExactPropagation.propagate(new core13.earlier.orbit.StateVector(
                    new core13.earlier.orbit.Vector3(s[0], s[1], s[2]),
                    new core13.earlier.orbit.Vector3(s[3], s[4], s[5])), mu, t);
                if (!(r instanceof core13.earlier.orbit.PropagationResult.Success ok)) {
                    return null;
                }
                var p = ok.state().position();
                var v = ok.state().velocity();
                return new double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()};
            }
            var start = new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5]));
            StateVector end;
            if (hops) {
                var r = HopCoast.stateAt(new AstroState("spacemod:body", 0, start), mu, t);
                if (!(r instanceof CoastResult.Success ok) || !ok.accuracyGuaranteed()) {
                    return null;
                }
                end = ok.state().state();
            } else {
                var r = ExactPropagation.propagate(start, mu, t);
                if (!(r instanceof PropagationResult.Success ok) || !ok.diagnostics().accuracyGuaranteed()) {
                    return null;
                }
                end = ok.state();
            }
            var p = end.position();
            var v = end.velocity();
            return new double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()};
        }

        boolean agrees(long t) {
            if (hops || !engine.equals("candidate")) {
                return true;
            }
            Boolean same = watch == null ? Boolean.valueOf(compare(t))
                : watch.call("t=" + t + " us: " + describe(), () -> compare(t));
            return same == null || same;
        }

        private boolean compare(long t) {
            double dt = t / 1e6;
            var a = Engine.CANDIDATE.run(s, mu, dt);
            var b = Engine.EARLIER.run(s, mu, dt);
            return a.ok() == b.ok() && java.util.Arrays.equals(a.state(), b.state());
        }

        String describe() {
            return new Orbits.Span(s, mu, 0).describe() + (hops ? " (hop coast)" : "");
        }
    }

    /**
     * The families. "kept" are the ellipses whose bits R3 fixes: a violation there would mean that
     * R3 contradicts itself.
     */
    private static final String[] FAMILIES = {"fast or from below R/2", "apoapsis to periapsis", "ellipses", "kept",
        "hop coasts"};

    private static final String ENGINE = System.getProperty("core13.engine", "candidate");

    static Path path(double[] s, double mu, boolean hops, String engine, Watch watch) {
        Ref.Conic c = Ref.conic(s, mu);
        double period = c.period().hi();
        double tp = c.sigma().hi() < 0 || Double.isFinite(period) ? Rule.toPeriapsis(s, mu, 1) : -1;
        return new Path(s, mu, KeepTest.half(mu), c, tp > 0 && tp < 1e12 ? (long) (tp * 1e6) : -1, hops, engine, watch);
    }

    private static Path draw(Random g, String family, int i, Watch watch) {
        if (family.equals("kept") || family.equals("ellipses")) {
            Orbits.Span p = family.equals("kept") ? KeepTest.mild(g, i % 4) : KeepTest.ellipse(g, i % 3);
            return p != null && Orbits.supported(p.s(), p.mu(), 1) ? path(p.s(), p.mu(), false, ENGINE, watch) : null;
        }
        int body = g.nextInt(3);
        double mu = Orbits.MU[body];
        double half = Orbits.R[body] / 2;
        double[] s;
        switch (family) {
            case "fast or from below R/2" -> {
                double e = i % 3 == 0 ? 1 - Orbits.log(g, 1e-8, 0.5) : 1 + Orbits.log(g, 1e-9, 9);
                double q = e < 1 ? half * Orbits.log(g, 0.01, 0.9) : half * Orbits.log(g, 0.1, 20);
                double ratio = e < 1 ? 1 + g.nextDouble() * (half / q - 1) * 0.99 : 1 + Orbits.log(g, 1e-3, 1000);
                s = Orbits.fromPeriapsis(g, mu, q, e, ratio, g.nextInt(3) > 0);
            }
            default -> {
                // Apoapsis no farther than a fall of 30 days (or a few hops) allows.
                double days = Orbits.log(g, 0.02, family.equals("hop coasts") ? 90 : 30);
                double a = Math.cbrt(mu * Math.pow(days * 86400 / Math.PI, 2));
                double e = g.nextInt(3) == 0 ? 0.59 + 0.4 * g.nextDouble() : 1 - half * Orbits.log(g, 0.3, 30) / a;
                if (!(e > 0.3 && e < 1)) {
                    return null;
                }
                double nu = Math.PI + (g.nextInt(3) - 1) * Orbits.log(g, 1e-9, 1);
                s = Orbits.state(g, mu, a * (1 - e * e) / (1 + e * Math.cos(nu)), e, nu);
                if (g.nextInt(4) == 0) {     // along the axes, as in CR-2's cases
                    double r = Orbits.norm(s, 0);
                    s = new double[] {r, 0, 0, 0, Orbits.norm(s, 3), 0};
                }
            }
        }
        return s != null && Orbits.supported(s, mu, 1) ? path(s, mu, family.equals("hop coasts"), ENGINE, watch) : null;
    }

    /** The ratio of the second difference at {@code t} to its bound, or NaN outside the claim. */
    static double ratio(Path p, long t) {
        double[] a = t < 1 ? null : p.at(t - 1);
        double[] b = a == null ? null : p.at(t);
        double[] c = b == null ? null : p.at(t + 1);
        if (c == null) {
            return Double.NaN;
        }
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double d = (c[i] - b[i]) - (b[i] - a[i]);
            sum += d * d;
        }
        return Math.sqrt(sum) / (K_EPS * Orbits.norm(b, 0));
    }

    private static final class Tally {
        final Cases.Failures bad = new Cases.Failures();
        final AtomicLong s1 = new AtomicLong();
        final AtomicLong s2 = new AtomicLong();
        final AtomicLong switches = new AtomicLong();
        private double worst1;
        private double worst2;

        synchronized void s1(double ratio) {
            s1.incrementAndGet();
            worst1 = Math.max(worst1, ratio);
        }

        synchronized void s2(double ratio) {
            s2.incrementAndGet();
            worst2 = Math.max(worst2, ratio);
        }
    }

    private record Rough(Path path, long t, double ratio) {}

    private static double second(Path p, long t, Tally tally) {
        double ratio = ratio(p, t);
        if (!Double.isNaN(ratio)) {
            tally.s1(ratio);
            if (!(ratio <= 1)) {
                tally.bad.add("S1 " + ratio + " of the limit at t=" + t + " us: " + p.describe());
            }
        }
        return ratio;
    }

    private static void departure(Path p, long from, long to, Tally tally) {
        if (from < 0 || to < 0 || from == to || p.hops) {
            return;
        }
        double[] a = p.at(from);
        double[] b = p.at(to);
        if (a == null || b == null) {
            return;
        }
        double m = Math.min(Orbits.norm(a, 0), Orbits.norm(b, 0));
        double inward = a[0] * a[3] + a[1] * a[4] + a[2] * a[5];
        double outward = b[0] * b[3] + b[1] * b[4] + b[2] * b[5];
        boolean across = (from < to ? inward < 0 && outward > 0 : inward > 0 && outward < 0)
            || Math.abs(to - from) / 1e6 > p.conic.period().hi() / 2;
        if (across) {
            m = p.conic.q().hi();
            if (m < p.nearest) {
                return;
            }
        }
        double tau = (to - from) / 1e6;
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double d = b[i] - a[i] - a[i + 3] * tau;
            sum += d * d;
        }
        double curve = p.mu / (m * m) * tau * tau / 2;
        double limit = curve + K_EPS * Math.max(Orbits.norm(a, 0), Orbits.norm(b, 0));
        tally.s2((Math.sqrt(sum) - curve) / (limit - curve));
        if (!(Math.sqrt(sum) <= limit)) {
            tally.bad.add("S2 " + Math.sqrt(sum) + " > " + limit + " from " + from + " to " + to + " us: " + p.describe());
        }
    }

    /** The two ellipses of CR-2, around the instants it gives. */
    @Test
    void casesOfTheSecondChangeRequest() {
        var tally = new Tally();
        for (int i = 0; i < 2; i++) {
            Path p = path(CR2[i], i == 0 ? Orbits.MU[1] : Orbits.MU[0], false, ENGINE, null);
            for (long t = CR2_AT[i] - 20_000; t <= CR2_AT[i] + 20_000; t++) {
                second(p, t, tally);
            }
        }
        Work.report("smooth-cr2.txt", tally.s1 + " second differences, worst " + 2048 * tally.worst1 + " eps |p|");
        tally.bad.check("CORE-11 R3 on CR-2's cases");
        assertTrue(tally.s1.get() == 80_002, "suite defect: " + tally.s1);
    }

    static final double[][] CR2 = {{4.7104952181961095e8, 0, 0, 0, 106.63523979016021, 0},
        {4.362810256459337e10, 0, 0, 0, 6973.910425279687, 0}};
    static final long[] CR2_AT = {574549709531L, 889256938529L};

    @TestFactory
    List<DynamicTest> pathsAreSmooth() {
        List<DynamicTest> out = new ArrayList<>();
        for (String family : FAMILIES) {
            out.add(DynamicTest.dynamicTest(family, () -> smooth(family)));
        }
        return out;
    }

    private static void smooth(String family) {
        var tally = new Tally();
        var watch = new Watch(tally.bad);
        List<Rough> rough = IntStream.range(0, Work.count(6000)).parallel().mapToObj(i -> {
            Random g = Orbits.rng("smooth " + family, i);
            Path p = draw(g, family, i, watch);
            return p == null ? null : visit(p, g, tally);
        }).filter(w -> w != null).sorted(Comparator.comparingDouble(Rough::ratio).reversed()).limit(100).toList();
        double random = tally.worst1;
        long before = tally.bad.count();
        IntStream.range(0, rough.size()).parallel().forEach(i -> climb(rough.get(i), Orbits.rng("rough " + family, i),
            family, tally));
        watch.finish();
        Work.report("smooth-" + family.replaceAll("[^a-zA-Z0-9]+", "-") + ".txt", family + ": " + tally.s1
            + " second differences, worst " + 2048 * random + " eps |p| in the samples, " + 2048 * tally.worst1
            + " after the search; " + tally.s2 + " departures, worst " + tally.worst2 + " of the limit; "
            + tally.switches + " changes of agreement scanned; " + before + " violations in the samples, "
            + tally.bad.count() + " in all");
        tally.bad.check("CORE-11 R3, " + family);
        assertTrue(tally.s1.get() > Work.count(100_000), "suite defect: " + tally.s1);
    }

    /** Samples one path; its least smooth instant. */
    private static Rough visit(Path p, Random g, Tally tally) {
        double period = p.conic.period().hi() * 1e6;
        double most = p.hops ? 4 * 2.592e12 : 2.592e12;
        long horizon = (long) Math.min(most, 1e6 * Orbits.log(g, 100, 2_592_000) + 3 * Math.max(0.0, p.periapsis));
        long[] times = new long[60];
        for (int k = 0; k < times.length; k++) {
            double t = switch (k % 4) {
                case 0 -> Orbits.log(g, 2, horizon);
                case 1 -> 1 + g.nextDouble() * (horizon - 1);
                default -> {                    // around a passage, the first or a later one
                    double turns = Double.isFinite(period) ? Math.floor(Math.max(0, (horizon - p.periapsis) / period)) : 0;
                    double centre = p.periapsis < 0 ? 0 : p.periapsis + period0(period) * Math.rint(g.nextDouble() * turns);
                    yield centre + (g.nextBoolean() ? 1 : -1) * Orbits.log(g, 1, 3.6e9);
                }
            };
            if (p.hops && k % 6 == 5) {         // across a hop boundary
                t = (1 + g.nextInt(3)) * 2.592e12 + g.nextInt(5) - 2;
            }
            times[k] = (long) Math.max(1, Math.min(horizon, t));
        }
        Rough worst = new Rough(p, times[0], 0);
        for (long t : times) {
            double ratio = second(p, t, tally);
            if (ratio > worst.ratio) {
                worst = new Rough(p, t, ratio);
            }
            departure(p, t, t + (g.nextBoolean() ? 1 : -1) * (long) Orbits.log(g, 1, 1e8), tally);
        }
        java.util.Arrays.sort(times);
        int found = 0;
        for (int k = 1; k < times.length && found < 6; k++) {
            long lo = times[k - 1];
            long hi = times[k];
            boolean low = p.agrees(lo);
            if (low == p.agrees(hi)) {
                continue;
            }
            while (hi - lo > 1) {
                long mid = lo + (hi - lo) / 2;
                if (p.agrees(mid) == low) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            found++;
            tally.switches.incrementAndGet();
            for (long d = -20; d <= 20; d++) {
                double ratio = second(p, lo + d, tally);
                if (ratio > worst.ratio) {
                    worst = new Rough(p, lo + d, ratio);
                }
                departure(p, lo + d, hi + g.nextInt(1000), tally);
            }
        }
        return worst;
    }

    private static double period0(double period) {
        return Double.isFinite(period) ? period : 0;
    }

    /** Small changes of the instant and of the orbit, keeping what is less smooth. */
    private static void climb(Rough start, Random g, String family, Tally tally) {
        Rough at = start;
        for (int k = 0; k < Work.count(3000); k++) {
            Path p = at.path;
            long t = at.t;
            if (g.nextInt(3) > 0) {
                t += (long) ((g.nextBoolean() ? 1 : -1) * Orbits.log(g, 1, Math.max(2, t * 0.3)));
            } else {
                double[] s = p.s.clone();
                double size = Orbits.log(g, 1e-16, 0.1) * g.nextGaussian();
                int from = g.nextInt(2) * 3;
                for (int j = 0; j < 3; j++) {
                    s[from + j] *= 1 + size;
                }
                if (!Orbits.supported(s, p.mu, 1)) {
                    continue;
                }
                p = path(s, p.mu, p.hops, p.engine, p.watch);
            }
            if (family.equals("kept") && !(p.conic.alpha().hi() > 0 && p.conic.e() <= KeepTest.MOST
                    && p.conic.r0().hi() >= p.nearest)) {
                continue;
            }
            double ratio = second(p, t, tally);
            if (ratio >= at.ratio) {
                at = new Rough(p, t, ratio);
            }
        }
    }
}
