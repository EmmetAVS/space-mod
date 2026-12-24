package core13;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import spacemod.motion.ExactPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-11 R3 on the paths whose results may change in this node: hyperbolas, and ellipses that
 * start closer than R/2, about the catalog bodies. Most instants lie where the candidate starts or
 * stops agreeing with the earlier propagator, which is where a change of method would show as a
 * jump. CORE-11's own suite covers the other paths.
 */
class SmoothTest {
    private static final double K_EPS = 2048 * 0x1p-53;

    private record Path(double[] s, double mu, double nearest, Ref.Conic conic, long periapsis) {
        double[] at(long t) {
            var r = ExactPropagation.propagate(new StateVector(new Vector3(s[0], s[1], s[2]),
                new Vector3(s[3], s[4], s[5])), mu, t);
            if (!(r instanceof PropagationResult.Success ok) || !ok.diagnostics().accuracyGuaranteed()) {
                return null;
            }
            var p = ok.state().position();
            var v = ok.state().velocity();
            double[] out = {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()};
            return Orbits.norm(out, 0) >= nearest ? out : null;
        }

        boolean agrees(long t) {
            double dt = t / 1e6;
            var a = Engine.CANDIDATE.run(s, mu, dt);
            var b = Engine.EARLIER.run(s, mu, dt);
            return a.ok() == b.ok() && java.util.Arrays.equals(a.state(), b.state());
        }

        String describe() {
            return new Orbits.Span(s, mu, 0).describe();
        }
    }

    private static Path draw(Random g, int i) {
        int body = g.nextInt(3);
        double mu = Orbits.MU[body];
        double half = Orbits.R[body] / 2;
        double e = i % 3 == 0 ? 1 - Orbits.log(g, 1e-8, 0.5) : 1 + Orbits.log(g, 1e-9, 9);
        double q = e < 1 ? half * Orbits.log(g, 0.01, 0.9) : half * Orbits.log(g, 0.1, 20);
        double ratio = e < 1 ? 1 + g.nextDouble() * (half / q - 1) * 0.99 : 1 + Orbits.log(g, 1e-3, 1000);
        double[] s = Orbits.fromPeriapsis(g, mu, q, e, ratio, g.nextInt(3) > 0);
        if (s == null || !Orbits.supported(s, mu, 1)) {
            return null;
        }
        Ref.Conic c = Ref.conic(s, mu);
        double tp = c.sigma().hi() < 0 ? Rule.toPeriapsis(s, mu, 1) : -1;
        return new Path(s, mu, half, c, tp < 3e6 && tp > 0 ? (long) (tp * 1e6) : -1);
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

    private static void second(Path p, long t, Tally tally) {
        double[] a = p.at(t - 1);
        double[] b = p.at(t);
        double[] c = p.at(t + 1);
        if (t < 1 || a == null || b == null || c == null) {
            return;
        }
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double d = (c[i] - b[i]) - (b[i] - a[i]);
            sum += d * d;
        }
        double size = Math.sqrt(sum);
        double limit = K_EPS * Orbits.norm(b, 0);
        tally.s1(size / limit);
        if (!(size <= limit)) {
            tally.bad.add("S1 " + size / limit + " of the limit at t=" + t + " us: " + p.describe());
        }
    }

    private static void departure(Path p, long from, long to, Tally tally) {
        if (from < 0 || to < 0 || from == to) {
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

    @Test
    void changedPathsAreSmooth() {
        var tally = new Tally();
        IntStream.range(0, Work.count(6000)).parallel().forEach(i -> {
            Random g = Orbits.rng("smooth", i);
            Path p = draw(g, i);
            if (p == null) {
                return;
            }
            long horizon = (long) Math.min(2.592e12, 1e6 * Orbits.log(g, 100, 2_592_000) + 3 * Math.max(0, p.periapsis));
            long[] times = new long[60];
            for (int k = 0; k < times.length; k++) {
                times[k] = k % 3 == 0 && p.periapsis > 0
                    ? Math.max(1, Math.min(horizon, p.periapsis + (long) ((g.nextBoolean() ? 1 : -1) * Orbits.log(g, 1, 3.6e9))))
                    : k % 3 == 1 ? (long) Orbits.log(g, 2, horizon) : 1 + (long) (g.nextDouble() * (horizon - 1));
                second(p, times[k], tally);
                departure(p, times[k], times[k] + (g.nextBoolean() ? 1 : -1) * (long) Orbits.log(g, 1, 1e8), tally);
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
                    second(p, lo + d, tally);
                    departure(p, lo + d, hi + g.nextInt(1000), tally);
                }
            }
        });
        Work.report("smooth.txt", tally.s1 + " second differences, worst " + tally.worst1 + " of K eps |p|; " + tally.s2
            + " departures, worst " + tally.worst2 + "; " + tally.switches + " changes of agreement scanned; "
            + tally.bad.count() + " violations");
        assertTrue(tally.s1.get() > Work.count(150_000), "suite defect: " + tally.s1);
        tally.bad.check("CORE-11 R3");
    }
}
