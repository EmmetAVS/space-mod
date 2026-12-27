package core14;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.Timeout;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;

/**
 * Acceptance criterion 3: S1 and S2 of CORE-11 R3 with K = 2048 on supported coasts about the Sun,
 * the Earth and the Moon, at any elapsed time in either direction. Dense runs of microseconds and
 * random instants, most of them around passages, half periods and the anchor, and a search that
 * starts from the least smooth instants.
 */
@Timeout(3600)
class SmoothnessTest {
    static final double K_EPS = 2048 * 0x1p-53;

    /** One coast; instants are elapsed microseconds, and those inside R / 2 give null. */
    private record Path(Orbit orbit, int body, long from, Coast coast) {
        static Path of(Orbit o, int body, long from) {
            return new Path(o, body, from, Paths.coast(o, from));
        }

        double[] at(long elapsed) {
            if (elapsed > Paths.LIMIT || elapsed < -Paths.LIMIT) {
                return null;
            }
            if (!(coast.at(from + elapsed) instanceof CoastResult.Success s)) {
                return null;
            }
            double[] x = Paths.six(s.state().state());
            return norm(x[0], x[1], x[2]) >= Paths.radius(body) / 2 ? x : null;
        }

        String describe() {
            return Paths.describe(orbit) + " from " + from;
        }
    }

    private record Rough(Path path, long t, double ratio) {}

    private static final class Tally {
        final Checks.Failures bad = new Checks.Failures();
        long s1;
        long s2;
        double worst1;
        double worst2;
        final double[] byAge = new double[3];

        synchronized void s1(double ratio, long t) {
            s1++;
            worst1 = Math.max(worst1, ratio);
            int age = Math.abs(t) <= Paths.HOP ? 0 : Math.abs(t) <= 1000 * Paths.YEAR ? 1 : 2;
            byAge[age] = Math.max(byAge[age], ratio);
        }

        synchronized void s2(double ratio) {
            s2++;
            worst2 = Math.max(worst2, ratio);
        }

        String text() {
            return String.format(Locale.ROOT, "S1: %d instants, worst %.1f eps |p| (to 30 days %.1f, to 1000 years %.1f,"
                + " later %.1f; limit 2048)%nS2: %d pairs, worst %.4f of the allowance K eps max(|p|)%n", s1,
                2048 * worst1, 2048 * byAge[0], 2048 * byAge[1], 2048 * byAge[2], s2, worst2);
        }
    }

    static double norm(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double second(Path p, long t, double[] a, double[] b, double[] c, Tally tally) {
        if (a == null || b == null || c == null) {
            return 0;
        }
        double[] d = new double[3];
        for (int i = 0; i < 3; i++) {
            d[i] = (c[i] - b[i]) - (b[i] - a[i]);
        }
        double ratio = norm(d[0], d[1], d[2]) / (K_EPS * norm(b[0], b[1], b[2]));
        tally.s1(ratio, t);
        if (!(ratio <= 1)) {
            tally.bad.add("S1 " + 2048 * ratio + " eps |p| at " + t + " us: " + p.describe());
        }
        return ratio;
    }

    private static double second(Path p, long t, Tally tally) {
        return second(p, t, p.at(t - 1), p.at(t), p.at(t + 1), tally);
    }

    /** S2 with the smallest distance of the exact motion between the two instants. */
    private static void departure(Path p, long s, long t, Tally tally) {
        double[] a = s == t ? null : p.at(s);
        double[] b = a == null ? null : p.at(t);
        if (b == null) {
            return;
        }
        Orbit o = p.orbit;
        Big from = Orbit.seconds(java.math.BigInteger.valueOf(Math.min(s, t)));
        Big to = Orbit.seconds(java.math.BigInteger.valueOf(Math.max(s, t)));
        Big passage = o.periapsis(0);
        if (o.period != null) {             // the first passage at or after the earlier instant
            passage = passage.add(o.period.mul(Big.of(from.sub(passage).div(o.period).rint())));
            if (passage.compareTo(from) < 0) {
                passage = passage.add(o.period);
            }
        }
        double m = Math.min(norm(a[0], a[1], a[2]), norm(b[0], b[1], b[2]));
        if (passage.compareTo(from) >= 0 && passage.compareTo(to) <= 0) {
            m = Math.min(m, o.q.value());
            if (m < Paths.radius(p.body) / 2) {
                return;
            }
        }
        Big tau = Orbit.seconds(java.math.BigInteger.valueOf(t).subtract(java.math.BigInteger.valueOf(s)));
        Big[] d = new Big[3];
        for (int i = 0; i < 3; i++) {
            d[i] = Big.of(b[i]).sub(Big.of(a[i])).sub(Big.of(a[i + 3]).mul(tau));
        }
        Big curve = o.bmu.div(Big.of(m).sq()).mul(tau.sq()).shift(-1);
        double allowance = K_EPS * Math.max(norm(a[0], a[1], a[2]), norm(b[0], b[1], b[2]));
        double over = Orbit.norm(d).sub(curve).value() / allowance;
        // The smallest distance is known to a relative 2^-52 or so, which matters once curve is large.
        double slack = 1e-14 * curve.value() / allowance;
        tally.s2(Math.max(0, over - slack));
        if (over > 1 + slack) {
            tally.bad.add("S2 exceeds A tau^2 / 2 by " + over + " of the allowance, from " + s + " to " + t + " us: "
                + p.describe());
        }
    }

    private static final String[] FAMILIES = {"craft orbits", "elongated", "falls", "escapes", "nearly parabolic",
        "anywhere"};

    @TestFactory
    List<DynamicTest> coastsAreSmooth() {
        List<DynamicTest> out = new ArrayList<>();
        for (int body = 0; body < 3; body++) {
            for (String family : FAMILIES) {
                int b = body;
                String name = Paths.GROUPS[body] + ", " + family;
                out.add(DynamicTest.dynamicTest(name, () -> smooth(b, family, name)));
            }
        }
        return out;
    }

    private static Path draw(Random g, int body, String family) {
        double mu = Paths.mu(body);
        double half = Paths.radius(body) / 2;
        long from = g.nextInt(3) == 0 ? 0 : (long) (g.nextDouble() * (1L << 61));
        Orbit o;
        if (family.equals("anywhere")) {
            o = Paths.draw(g, body, Paths.Family.values()[g.nextInt(Paths.Family.values().length)]);
        } else {
            double q = half * switch (family) {
                case "falls" -> Paths.log(g, 1e-3, 0.99);
                default -> Paths.log(g, 1, 300);
            };
            double f = switch (family) {
                case "craft orbits" -> 1 - (g.nextBoolean() ? Paths.log(g, 1e-9, 1e-2) : 0.72 * g.nextDouble());
                case "elongated" -> Paths.log(g, 1e-6, 0.28);
                case "falls" -> g.nextBoolean() ? Paths.log(g, 1e-6, 0.5) : -Paths.log(g, 1e-6, 9);
                case "escapes" -> -Paths.log(g, 1e-6, 9);
                default -> g.nextInt(5) == 0 ? 0 : (g.nextBoolean() ? 1 : -1) * Paths.log(g, 1e-16, 1e-9);
            };
            double top = f > 0 ? (2 - f) / f : 1e6;
            double least = Math.max(1, half * 0.5 / q);
            if (top <= least) {
                return null;
            }
            double ratio = g.nextInt(4) == 0 && f > 0 ? Math.max(least, top * (1 - Paths.log(g, 1e-12, 0.3)))
                : Paths.log(g, least, Math.min(top, 1e6));
            double[] s = Paths.state(g, mu, q * ratio, q, f, g.nextBoolean() ? 1 : -1);
            o = s == null ? null : new Orbit(s, mu);
        }
        return o == null || o.supported(1e-9) != 1 ? null : Path.of(o, body, from);
    }

    private static void smooth(int body, String family, String name) {
        var sampled = new Tally();
        List<Rough> rough = IntStream.range(0, Paths.count(2500)).parallel().mapToObj(i -> {
            Random g = Paths.rng("smooth " + name, i);
            Path p = draw(g, body, family);
            return p == null ? null : visit(p, g, sampled);
        }).filter(r -> r != null).sorted(Comparator.comparingDouble(Rough::ratio).reversed()).limit(32).toList();
        var searched = new Tally();
        IntStream.range(0, rough.size()).parallel().forEach(i ->
            climb(rough.get(i), Paths.rng("rough " + name, i), searched));
        Checks.report("smooth-" + name.replaceAll("[^A-Za-z0-9]+", "-") + ".txt", name + "\nsampled\n" + sampled.text()
            + "after the search\n" + searched.text());
        sampled.bad.check("CORE-11 S1 and S2, " + name);
        searched.bad.check("CORE-11 S1 and S2 after the search, " + name);
        assertTrue(sampled.s1 > Paths.count(50_000) && sampled.s2 > Paths.count(5_000),
            "suite defect: " + sampled.s1 + " and " + sampled.s2);
    }

    private static Rough visit(Path p, Random g, Tally tally) {
        Rough worst = new Rough(p, 0, 0);
        for (int k = 0; k < 24; k++) {
            long t = k == 0 ? g.nextInt(41) - 20 : Paths.elapsed(g, p.orbit);
            if (k % 4 == 0) {                   // a dense run
                double[] a = p.at(t - 2);
                double[] b = p.at(t - 1);
                for (long d = 0; d < 60; d++) {
                    double[] c = p.at(t + d);
                    double ratio = second(p, t + d - 1, a, b, c, tally);
                    if (ratio > worst.ratio) {
                        worst = new Rough(p, t + d - 1, ratio);
                    }
                    a = b;
                    b = c;
                }
            } else {
                double ratio = second(p, t, tally);
                if (ratio > worst.ratio) {
                    worst = new Rough(p, t, ratio);
                }
            }
            double scale = 1e6 * Orbit.timeScale(p.orbit.r0.value(), p.orbit.mu);
            long step = (long) Paths.log(g, 1, g.nextInt(4) == 0 ? Paths.LIMIT : 10 * scale);
            departure(p, t, t + (g.nextBoolean() ? step : -step), tally);
        }
        return worst.ratio > 0 ? worst : null;
    }

    private static void climb(Rough start, Random g, Tally tally) {
        Rough at = start;
        for (int k = 0; k < Paths.count(1500); k++) {
            Path p = at.path;
            long t = at.t;
            int kind = g.nextInt(6);
            if (kind == 0) {
                t = Paths.elapsed(g, p.orbit);
            } else if (kind < 4) {
                t += (long) ((g.nextBoolean() ? 1 : -1) * Paths.log(g, 1, 1e6 * Orbit.timeScale(p.orbit.r0.value(), p.orbit.mu)));
            } else {
                double[] s = p.orbit.s.clone();
                double size = Paths.log(g, 1e-16, 0.05) * g.nextGaussian();
                int from = 3 * g.nextInt(2);
                for (int j = 0; j < 3; j++) {
                    s[from + j] *= 1 + size;
                }
                Orbit o = new Orbit(s, p.orbit.mu);
                if (o.supported(1e-9) != 1) {
                    continue;
                }
                p = Path.of(o, p.body, p.from);
            }
            double ratio = second(p, t, tally);
            if (k % 8 == 0) {
                departure(p, t, t + g.nextInt(2_000_001) - 1_000_000, tally);
            }
            if (ratio >= at.ratio) {
                at = new Rough(p, t, ratio);
            }
        }
    }
}
