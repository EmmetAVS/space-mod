package core06;

import static core06.C.EARTH;
import static core06.C.MOON;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;

/**
 * Part of CORE-14's suite, in this package for CORE-06's reference. CORE-06 R6 as CR-1 and CR-2 left it:
 * in a burn interval in which the tank runs dry, measured from the start of the interval, up to 6 h
 * after it, and after exhaustion only where the time scale at {@code |r|} is at least 100 s. The wider
 * limits it had after exhaustion are superseded, so the table's apply.
 *
 * <p>The first case samples ordinary paths; the second dives deep inside the body and requires R6
 * wherever the time scale is long enough again, before, between and after the passes. The flag does not
 * depend on the instant.
 */
@Timeout(1200)
class AfterExhaustionTest {
    private static final long SIX_HOURS = 21_600 * S;
    private static final double SUN = 1.32712440041279e20;

    private static double timeScale(double mu, FlightResult.Success s) {
        double r = C.len(C.arr(s.state().state().position()));
        return Math.sqrt(r * r * r / mu);
    }

    /** At one instant of (T, b + 6 h]: the flag, and R6 from the anchor. */
    private static void check(C.Spec s, FlightPath path, long t, String what) {
        FlightResult.Success got = C.ok(path, t);
        assertTrue(got.accuracyGuaranteed(), "R7: accuracyGuaranteed after exhaustion, " + what + " at " + t);
        C.assertWithinR6(s, s.anchor(), got.state(), what + " at " + t + ", time scale "
            + timeScale(s.mu(), got) + " s");
    }

    @Test
    void afterExhaustionWhereTheTimeScaleIsAtLeast100s() {
        List<C.Spec> cases = new ArrayList<>();
        // Named: up and down from orbits about the three bodies, one turning, one out to escape.
        cases.add(spec(EARTH, 1000, 100_000, 3000, 0, a(7e6, 0, 0), a(0, 7546, 0), 2000,
            burn(0, Long.MAX_VALUE, 1, a(0, 1, 0), NONE)));
        cases.add(spec(EARTH, 1000, 5000, 3000, 0, a(7e6, 1e5, -3e4), a(20, 7560, 300), 100,
            burn(0, Long.MAX_VALUE, 1, a(0.6, 0.8, 0), a(0, 0, 0.0001))));
        cases.add(spec(EARTH, 1000, 30_000, 3500, 0, a(4.2e7, 0, 0), a(0, 3074, 10), 500,
            burn(0, Long.MAX_VALUE, 0.7, a(0, -1, 0), NONE)));
        cases.add(spec(MOON, 1000, 20_000, 3000, 0, a(2.5e6, 0, 0), a(0, 1500, 20), 200,
            burn(0, Long.MAX_VALUE, 1, a(0, 1, 0), NONE)));
        cases.add(spec(SUN, 1000, 5000, 30_000, 0, a(1.5e11, 0, 1e9), a(100, 29_700, 5), 100,
            burn(0, Long.MAX_VALUE, 1, a(0, 1, 0), NONE)));
        Random g = new Random(20261225);
        for (int i = 0; i < 20; i++) {
            double mu = i % 2 == 0 ? EARTH : MOON;
            double r = (i % 2 == 0 ? 6.6e6 : 1.8e6) * (1 + 3 * g.nextDouble());
            double v = Math.sqrt(mu / r);
            double[] d = {g.nextGaussian(), g.nextGaussian(), g.nextGaussian()};
            double n = C.len(d);
            cases.add(spec(mu, 1000, 2000 + 20_000 * g.nextDouble(), 3000, 0, a(r, 0, 0),
                a(v * 0.1 * g.nextGaussian(), v * (0.9 + 0.3 * g.nextDouble()), v * 0.3 * g.nextGaussian()),
                20 + 200 * g.nextDouble(), burn(0, Long.MAX_VALUE, 1, a(d[0] / n, d[1] / n, d[2] / n), NONE)));
        }
        int checked = 0;
        for (int i = 0; i < cases.size(); i++) {
            C.Spec s = cases.get(i);
            FlightPath path = s.path();
            long dry = path.propellantExhaustedAt().orElseThrow();
            assertTrue(dry < SIX_HOURS / 2, "suite defect: dry at " + dry);
            for (long t : new long[] {dry + 1, dry + 600 * S, dry + (long) (g.nextDouble() * (SIX_HOURS - dry)),
                    dry + (long) (g.nextDouble() * (SIX_HOURS - dry)), SIX_HOURS}) {
                if (path.at(t) instanceof FlightResult.Success x && timeScale(s.mu(), x) >= 100) {
                    check(s, path, t, "case " + i);
                    checked++;
                }
            }
        }
        assertTrue(checked > 80, "suite defect: " + checked);
    }

    // Deep inside the body

    private static final double[] R = {7e6, 0, 0};
    private static final double[] V = {0, 7546.053290107541, 0};
    private static final double THRUST = 1e5;
    private static final double VE = 3000;

    /** Retrograde from a low circle until dry. */
    private static C.Spec retrograde(double propellant) {
        return spec(EARTH, 1000, THRUST, VE, 0, R, V, propellant, burn(0, Long.MAX_VALUE, 1, a(0, -1, 0), NONE));
    }

    /** The periapsis distance of the reference's coast from exhaustion, negative once the craft goes backwards. */
    private static double periapsis(double propellant) {
        // Just after exhaustion: the angular momentum and energy are constant from there on.
        long t = (long) Math.ceil(propellant * VE / THRUST * 1e6);
        C.Spec s = retrograde(propellant);
        Hp.Solution x = Hp.solve(EARTH, 1000, THRUST, VE, R, V, propellant, s.burns().get(0), t);
        double[] r = {x.r()[0].doubleValue(), x.r()[1].doubleValue(), x.r()[2].doubleValue()};
        double[] v = {x.v()[0].doubleValue(), x.v()[1].doubleValue(), x.v()[2].doubleValue()};
        BigDecimal[] h = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            int j = (i + 1) % 3;
            int k = (i + 2) % 3;
            h[i] = x.r()[j].multiply(x.v()[k], Hp.MC).subtract(x.r()[k].multiply(x.v()[j], Hp.MC), Hp.MC);
        }
        double h2 = Hp.dot(h, h).doubleValue();
        double energy = C.len(v) * C.len(v) / 2 - EARTH / C.len(r);
        double e = Math.sqrt(Math.max(0, 1 + 2 * energy * h2 / (EARTH * EARTH)));
        return Math.signum(h[2].doubleValue()) * h2 / EARTH / (1 + e);
    }

    /** The propellant whose burn leaves a periapsis of {@code q}, by the reference alone. */
    private static double propellantFor(double q) {
        double lo = 4000;      // too little: the periapsis is higher
        double hi = lo;
        while (periapsis(hi) > q) {
            lo = hi;
            hi += 250;
            assertTrue(hi < 20_000, "suite defect: no periapsis of " + q);
        }
        for (int i = 0; i < 60 && hi - lo > 1e-9; i++) {
            double mid = (lo + hi) / 2;
            if (periapsis(mid) > q) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static double radius(FlightPath path, long t) {
        return C.len(C.arr(C.ok(path, t).state().state().position()));
    }

    /** Just outside the radius at which the time scale is 100 s. */
    private static final double EDGE = 1.0005 * Math.cbrt(1e4 * EARTH);

    /** The instant of least radius near {@code guess}. */
    private static long pass(FlightPath path, long guess, long reach) {
        long from = guess - reach;
        long to = guess + reach;
        while (to - from > 2) {
            long m1 = from + (to - from) / 3;
            long m2 = to - (to - from) / 3;
            if (radius(path, m1) < radius(path, m2)) {
                to = m2;
            } else {
                from = m1;
            }
        }
        return (from + to) / 2;
    }

    /** The first instant at or outside {@code EDGE}, going from {@code inside} to {@code outside}. */
    private static long edge(FlightPath path, long inside, long outside) {
        while (Math.abs(outside - inside) > 1) {
            long mid = (inside + outside) >>> 1;
            if (radius(path, mid) < EDGE) {
                inside = mid;
            } else {
                outside = mid;
            }
        }
        return outside;
    }

    @Test
    void afterADiveWhereTheTimeScaleIsAtLeast100sAgain() {
        List<String> failures = new ArrayList<>();
        for (double q : new double[] {500_000, 50_000, 6600, 1000, 200}) {
            C.Spec s = retrograde(propellantFor(q));
            FlightPath path = s.path();
            long dry = path.propellantExhaustedAt().orElseThrow();
            long best = dry;
            for (long t = dry; t < SIX_HOURS; t += S) {
                if (radius(path, t) < radius(path, best)) {
                    best = t;
                } else if (t > best + 100 * S) {
                    break;
                }
            }
            long first = pass(path, best, 2 * S);
            double reached = radius(path, first);
            assertTrue(reached < 1.5 * q && reached > 0.5 * q, "suite defect: passes at " + reached + " for " + q);
            // The period of the coast, to choose instants by.
            var at = C.ok(path, dry).state().state();
            double speed = C.len(C.arr(at.velocity()));
            double axis = 1 / (2 / C.len(C.arr(at.position())) - speed * speed / EARTH);
            long period = (long) (2 * Math.PI * Math.sqrt(axis * axis * axis / EARTH) * 1e6);
            long last = (SIX_HOURS - first - period / 2) / period;
            assertTrue(last > 2, "suite defect: " + last);
            List<Long> instants = new ArrayList<>(List.of(SIX_HOURS));
            for (long k : new long[] {0, 1, 2, last}) {
                long nearest = pass(path, first + k * period, 30 * S);
                long in = edge(path, nearest, nearest - period / 2);
                long out = edge(path, nearest, nearest + period / 2);
                for (long t : new long[] {in, in - 10 * S, out, out + 10 * S, out + 100 * S, nearest + period / 2}) {
                    instants.add(t);
                }
                // At the pass itself only the flag stands.
                assertTrue(C.ok(path, nearest).accuracyGuaranteed(), "R7 at the pass, " + q);
            }
            int checked = 0;
            for (long t : instants) {
                if (t <= dry || t > SIX_HOURS || radius(path, t) < EDGE) {
                    continue;
                }
                try {
                    check(s, path, t, "periapsis " + q + " m");
                    checked++;
                } catch (AssertionError e) {
                    failures.add(e.getMessage());
                    break;      // one for each periapsis
                }
            }
            assertTrue(checked > 15 || !failures.isEmpty(), "suite defect: " + checked + " for " + q);
        }
        assertTrue(failures.isEmpty(), String.join("\n\n", failures));
    }
}
