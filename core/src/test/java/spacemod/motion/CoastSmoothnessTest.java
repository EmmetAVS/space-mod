package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.motion.CoastCases.Case;
import spacemod.motion.CoastCases.Family;
import spacemod.orbit.PreparedCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-14 R3: CORE-11's S1 (the second difference of position over three neighbouring microseconds)
 * and S2 (the departure from {@code p(s) + v(s)·τ} beyond {@code A·τ²/2}) up to the clock limit and
 * with no bound on the span. Both are read in units of ε times the distance; 2048 is allowed.
 */
class CoastSmoothnessTest {
    private static final double EPS = 0x1p-53;
    /** Far below the 2048 allowed, so that a rise shows before it becomes a failure. */
    private static final double EXPECTED = 256;
    private static final String[] NAMES = {"Earth", "Moon", "Sun"};

    private record Reading(double s1, double s2, String what) {
        double worst() {
            return Math.max(s1, s2);
        }
    }

    private static final Reading NONE = new Reading(-1, -1, "");

    private static Vector3 position(PreparedCoast c, long t) {
        StateVector s = c.at(0, t).state();
        return s == null ? null : s.position();
    }

    /** S1 at {@code t}, and S2 from {@code t} to {@code u}; 0 where the statement does not apply. */
    private static Reading read(PreparedCoast c, double mu, double radius, long t, long u, String what) {
        Vector3 a = position(c, t - 1);
        StateVector here = c.at(0, t).state();
        Vector3 b = position(c, t + 1);
        if (a == null || here == null || b == null) {
            return NONE;
        }
        Vector3 p = here.position();
        double d = p.norm();
        if (!(Math.min(d, Math.min(a.norm(), b.norm())) >= radius / 2)) {
            return NONE;
        }
        double s1 = b.minus(p).minus(p.minus(a)).norm() / (EPS * d);
        Vector3 q = position(c, u);
        double s2 = 0;
        if (q != null) {
            double near = c.passesPeriapsis(0, Math.min(t, u), Math.max(t, u)) ? c.periapsis()
                    : Math.min(d, q.norm());
            if (near >= radius / 2) {
                double tau = (u - t) / 1e6;
                double excess = q.minus(p).minus(here.velocity().scale(tau)).norm()
                        - mu / (near * near) * tau * tau / 2;
                s2 = excess / (EPS * Math.max(d, q.norm()));
            }
        }
        return new Reading(s1, s2, what + " t=" + t + " u=" + u);
    }

    private static Reading worse(Reading a, Reading b) {
        return new Reading(Math.max(a.s1, b.s1), Math.max(a.s2, b.s2), a.worst() >= b.worst() ? a.what : b.what);
    }

    private static Reading orbit(SplittableRandom g, int body, Family family) {
        double mu = CoastCases.BODIES[body][0];
        double radius = CoastCases.BODIES[body][1];
        Case c;
        do {
            c = CoastCases.random(g, family);
        } while (c.mu() != mu);
        PreparedCoast coast = new PreparedCoast(c.start(), mu);
        Reading worst = NONE;
        for (int i = 0; i < 40; i++) {
            long t = i % 8 == 0 ? g.nextLong(-3, 4) : CoastCases.elapsed(g, c);
            long delta = (long) CoastCases.logUniform(g, 1, i % 2 == 0 ? 1e8 : 4e18);
            // Runs of neighbouring instants, which is where a change of branch would show.
            for (int k = 0; k < 4; k++) {
                long at = t + k;
                long u = at >= 0 ? at - delta : at + delta;
                worst = worse(worst, read(coast, mu, radius, at, g.nextBoolean() && Math.abs(at) < 1e18 ? at + delta : u,
                        c.toString()));
            }
        }
        return worst;
    }

    private static void sweep(int orbits, long seed) {
        StringBuilder report = new StringBuilder();
        boolean good = true;
        for (int b = 0; b < 3; b++) {
            for (Family family : Family.values()) {
                if (family == Family.PARABOLIC) {
                    continue; // its μ is not a body's
                }
                int body = b;
                Reading worst = LongStream.range(0, orbits).parallel()
                        .mapToObj(i -> orbit(new SplittableRandom(seed + 31 * i), body, family))
                        .reduce(NONE, CoastSmoothnessTest::worse);
                report.append(String.format("%-6s%-16s S1=%7.1f S2=%7.1f%n", NAMES[b], family, worst.s1, worst.s2));
                if (!(worst.s1 >= 0 && worst.worst() <= EXPECTED)) {
                    good = false;
                    report.append(worst.what).append(System.lineSeparator());
                }
            }
        }
        System.out.print(report);
        assertTrue(good, report::toString);
    }

    @Test
    void smoothUpToTheClockLimit() {
        sweep(300, 3);
    }

    @Test
    @Tag("slow")
    void smoothUpToTheClockLimitLarge() {
        sweep(20_000, 1_000_033);
    }

    @Test
    @Tag("slow")
    void targetedSearch() {
        Reading worst = LongStream.range(0, 1500).parallel().mapToObj(i -> {
            SplittableRandom g = new SplittableRandom(99 + i);
            Reading best = NONE;
            double[] at = null; // body, log periapsis/radius, log |1 - e|, side of 1, anomaly, turns, phase
            for (int k = 0; k < 4000; k++) {
                double[] x;
                if (k < 800 || at == null) {
                    x = new double[] {g.nextInt(3), Math.log(0.5) + 8 * g.nextDouble(), -14 * g.nextDouble() + 0.9,
                        g.nextInt(3), 2 * g.nextDouble() - 1, 40 * g.nextDouble(), 20 * g.nextDouble() - 10};
                } else {
                    x = at.clone();
                    int j = new int[] {1, 2, 4, 5, 6}[g.nextInt(5)];
                    x[j] += (g.nextDouble() - 0.5) * Math.pow(10, -6 * g.nextDouble());
                }
                double away = Math.pow(10, x[2]);
                double e = x[3] == 0 ? 1 + away : 1 - away;
                if (e < 0 || e > 9.99 || Math.abs(x[4]) >= 0.999 || x[1] < Math.log(0.5)) {
                    continue;
                }
                double mu = CoastCases.BODIES[(int) x[0]][0];
                double radius = CoastCases.BODIES[(int) x[0]][1];
                double rp = radius * Math.exp(x[1]);
                double nu = x[4] * (e < 1 ? Math.PI : Math.acos(-1 / e));
                StateVector s = CoastCases.conic(new SplittableRandom(i), mu, rp, e, nu);
                if (s.position().norm() > 1.4999e13) {
                    continue;
                }
                PreparedCoast c = new PreparedCoast(s, mu);
                double t = c.apsis(0, 0) + Math.sinh(x[6]) * Math.sqrt(rp * rp * rp / mu) * 1e6;
                if (c.elliptic()) {
                    double period = c.apsis(0, 2) - (double) c.apsis(0, 0);
                    t += Math.rint(Math.exp(x[5]) / period) * period;
                }
                if (!(Math.abs(t) < 0x1p62)) {
                    continue;
                }
                Reading r = read(c, mu, radius, (long) t, (long) t + g.nextLong(-1000, 1000), Arrays.toString(x));
                if (r.worst() > best.worst()) {
                    best = r;
                    at = x;
                }
            }
            return best;
        }).max(Comparator.comparingDouble(Reading::worst)).orElseThrow();
        System.out.printf("targeted S1=%.1f S2=%.1f worst at %s%n", worst.s1, worst.s2, worst.what);
        assertTrue(worst.worst() <= EXPECTED, worst::toString);
    }
}
