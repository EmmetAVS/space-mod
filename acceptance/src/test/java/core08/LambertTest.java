package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Lambert;

/** Acceptance criterion 4: R6. */
class LambertTest {
    private static final double EARTH = 3.98600435507e14;
    private static final double DEGREE = Math.toRadians(1);

    private static void near(double[] expected, Lambert.Arc got) {
        double[] x = {got.departureVelocity().x(), got.departureVelocity().y(), got.departureVelocity().z(),
            got.arrivalVelocity().x(), got.arrivalVelocity().y(), got.arrivalVelocity().z()};
        for (int i = 0; i < 6; i += 3) {
            double d = Math.sqrt(Math.pow(x[i] - expected[i], 2) + Math.pow(x[i + 1] - expected[i + 1], 2)
                + Math.pow(x[i + 2] - expected[i + 2], 2));
            assertTrue(d <= 1e-5, () -> d + " m/s from the reference: " + got);
        }
    }

    @Test
    void referenceCases() {
        Vector3 up = T.v(0, 0, 1);
        Vector3 a = T.v(15945340, 0, 0);
        Vector3 b = T.v(12214838.99, 10249467.31, 0);
        Vector3 c = T.v(7e6, 0, 0);
        Vector3 d = T.v(-4e6, 6e6, 1e6);
        List<Lambert.Arc> one = Lambert.solve(EARTH, a, b, 4560 * T.S, up, 0);
        assertEquals(1, one.size());
        near(new double[] {2058.913317, 2915.964343, 0, -3451.564811, 910.314266, 0}, one.get(0));
        one = Lambert.solve(EARTH, a, b, 4560 * T.S, T.v(0, 0, -1), 0);
        assertEquals(1, one.size());
        near(new double[] {-3811.157955, -2003.853998, 0, 4207.568833, 914.723961, 0}, one.get(0));
        one = Lambert.solve(EARTH, c, d, 1500 * T.S, up, 0);
        assertEquals(1, one.size());
        near(new double[] {-2486.536219, 8246.147232, 1374.357872, -8177.711477, -2164.190440, -360.698407}, one.get(0));
        List<Lambert.Arc> two = Lambert.solve(EARTH, c, d, 21600 * T.S, up, 2);
        assertEquals(2, two.size());
        near(new double[] {5158.503841, 6260.861504, 1043.476917, -2337.312679, -7450.538613, -1241.756436}, two.get(0));
        near(new double[] {-2300.061263, 8190.902903, 1365.150484, -8029.621196, -2289.648286, -381.608048}, two.get(1));
        one = Lambert.solve(EARTH, c, d, 600 * T.S, up, 0);
        assertEquals(1, one.size());
        near(new double[] {-15359.841292, 12812.438876, 2135.406479, -19022.709037, 6112.295523, 1018.715920}, one.get(0));
        one = Lambert.solve(EARTH, c, T.v(-9e6, 0, 0), 3600 * T.S, up, 0);
        assertEquals(1, one.size());
        near(new double[] {60.815878, 8003.798116, 0, 60.815878, -6225.176312, 0}, one.get(0));
    }

    enum Family { ANY, NEAR_0, NEAR_180, NEAR_360, PARABOLIC, HYPERBOLIC, MANY_TURNS, SHORTEST }

    record Problem(double mu, Vector3 from, Vector3 to, long micros, Vector3 normal) {}

    /** A problem in R6's range, or null. */
    static Problem draw(Random g, Family family) {
        double mu = g.nextInt(3) == 0 ? T.log(g, 1e-2, 2e20) : T.mu(T.BODIES[g.nextInt(3)]);
        double low = Math.max(10, Math.cbrt(1e4 * mu)) * 1.0001;
        double r1 = T.spread(g, low, Math.min(1.5e13, g.nextBoolean() ? 1e4 * low : 1.5e13) * 0.9999);
        double ratio = g.nextInt(3) == 0 ? 1 + T.log(g, 1e-15, 1) : T.spread(g, 1, 99.99);
        double r2 = g.nextBoolean() ? r1 * ratio : r1 / ratio;
        double angle = switch (family) {
            case NEAR_0 -> T.spread(g, 0.0101 * DEGREE, 2 * DEGREE);
            case NEAR_180 -> Math.PI + (g.nextInt(8) == 0 ? 0 : (g.nextBoolean() ? 1 : -1) * T.log(g, 1e-12, DEGREE));
            case NEAR_360 -> 2 * Math.PI - T.spread(g, 0.0101 * DEGREE, 2 * DEGREE);
            default -> 0.0101 * DEGREE + (2 * Math.PI - 0.0202 * DEGREE) * g.nextDouble();
        };
        Vector3 up = g.nextInt(4) == 0 ? T.v(1, 0, 0) : T.randomUnit(g);
        Vector3 plane = up.equals(T.v(1, 0, 0)) ? T.v(0, 0, 1) : T.randomAcross(g, up);
        Vector3 from = up.scale(r1);
        Vector3 to = T.turn(up, plane, angle).scale(r2);
        // Tilted by up to 89 degrees from the plane's normal, and of any length.
        double tilt = g.nextInt(3) == 0 ? 0 : (g.nextInt(4) == 0 ? 88.9 : 88.9 * g.nextDouble()) * DEGREE;
        Vector3 normal = T.turn(plane, T.randomAcross(g, plane), tilt).scale(g.nextBoolean() ? 1 : T.log(g, 1e-60, 1e60));
        double mean = (r1 + r2) / 2;
        double period = 2 * Math.PI * Orbit.timeScale(mean, mu);
        Lam.Pair p = new Lam.Pair(mu, from, to, normal);
        double parabolic = p.time(1) / p.unit;
        double seconds = switch (family) {
            case PARABOLIC -> parabolic * (1 + (g.nextInt(5) == 0 ? 0 : g.nextGaussian() * T.log(g, 1e-15, 1e-2)));
            case HYPERBOLIC -> parabolic * T.log(g, 1e-2, 1);
            case MANY_TURNS -> period * T.spread(g, 2, 49.99);
            case SHORTEST -> p.shortest(1 + g.nextInt(40)) * (1 + (g.nextBoolean() ? 1 : -1) * T.log(g, 1.1e-6, 1e-2));
            default -> period * T.spread(g, 0.0201, 49.99);
        };
        double micros = Math.rint(seconds * 1e6);
        if (!(seconds >= 0.02 * period && seconds <= 50 * period && micros >= 1 && micros < 9e18)) {
            return null;
        }
        return new Problem(mu, from, to, (long) micros, normal);
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void everyCoastBetweenTwoPoints(Family family) {
        T.Failures bad = new T.Failures();
        T.Worst position = new T.Worst("miss / limit");
        T.Worst velocity = new T.Worst("arrival velocity / limit");
        AtomicInteger solved = new AtomicInteger();
        AtomicInteger unsupported = new AtomicInteger();
        T.parallel(T.count(4000), i -> {
            Random g = T.rng("lambert " + family, i);
            Problem q;
            do {
                q = draw(g, family);
            } while (q == null);
            Lam.Pair p = new Lam.Pair(q.mu, q.from, q.to, q.normal);
            int most = (int) (q.micros / 1e6 * p.unit / Math.PI);
            TreeSet<Integer> turns = new TreeSet<>(List.of(0, 1, 2, Math.max(0, most - 1), most, most + 1));
            turns.add(g.nextInt(most + 1));
            for (int n : turns) {
                String text = q + " with " + n + " turns";
                List<Lambert.Arc> arcs;
                try {
                    arcs = Lambert.solve(q.mu, q.from, q.to, q.micros, q.normal, n);
                } catch (RuntimeException e) {
                    bad.add("R11: threw " + e + ": " + text);
                    continue;
                }
                Boolean range = supported(q, p, n);
                if (!Boolean.TRUE.equals(range)) {
                    unsupported.incrementAndGet();
                }
                count(arcs, p, q, n, range, bad, text);
                double last = -1;
                for (Lambert.Arc arc : arcs) {
                    solved.incrementAndGet();
                    double speed = arc.departureVelocity().norm();
                    double before = last;
                    bad.require(speed > before, () -> "R6: speeds " + before + ", " + speed + " are not in order: " + text);
                    last = speed;
                    check(q, p, n, arc, position, velocity, bad, text, Boolean.TRUE.equals(range));
                }
            }
        });
        T.report("lambert-" + family + ".txt", position + "\n" + velocity + "\narcs: " + solved
            + "\nproblems with a coast that is not supported: " + unsupported);
        bad.check("Lambert, " + family);
    }

    /** Whether each coast that solves the problem is supported (CORE-14 R3) and has a state on the way. */
    private static Boolean supported(Problem q, Lam.Pair p, int turns) {
        double[] all = p.all(q.micros / 1e6, turns);
        for (double x : all) {
            Orbit o = new Orbit(new StateVector(q.from, p.velocity1(x)), q.mu);
            if (o.supported(1e-5) != 1 || o.q.div(o.r0).value() < 1.01e-6 && p.least(q.mu, x, turns) < 2e-6 * p.r1) {
                return false;
            }
        }
        return true;
    }

    private static void count(List<Lambert.Arc> arcs, Lam.Pair p, Problem q, int turns, Boolean range, T.Failures bad,
                              String text) {
        if (!Boolean.TRUE.equals(range)) {
            bad.require(arcs.size() <= 2, () -> "R6: " + arcs.size() + " arcs: " + text);
            return;
        }
        if (turns == 0) {
            bad.require(arcs.size() == 1, () -> "R6: " + arcs.size() + " arcs, not one: " + text);
            return;
        }
        double shortest = p.shortest(turns);
        double seconds = q.micros / 1e6;
        if (Math.abs(seconds / shortest - 1) <= 1.001e-6) {
            bad.require(arcs.size() <= 2, () -> "R6: " + arcs.size() + " arcs: " + text);
        } else {
            int due = seconds > shortest ? 2 : 0;
            bad.require(arcs.size() == due, () -> "R6: " + arcs.size() + " arcs, not " + due + ", with " + seconds
                + " s against a shortest time of " + shortest + " s: " + text);
        }
    }

    private static void check(Problem q, Lam.Pair p, int turns, Lambert.Arc arc, T.Worst position, T.Worst velocity,
                              T.Failures bad, String text, boolean range) {
        if (!arc.departureVelocity().isFinite() || !arc.arrivalVelocity().isFinite()) {
            bad.add("R6: not finite: " + arc + ": " + text);
            return;
        }
        Big[] from = Ideal.big(q.from);
        Big[] to = Ideal.big(q.to);
        Big[] normal = Ideal.big(q.normal);
        Orbit o = new Orbit(new StateVector(q.from, arc.departureVelocity()), q.mu);
        // The plane, exactly: from x to, or where they are opposite the one nearest to perpendicular to normal.
        Big[] cross = Orbit.cross(from, to);
        double open = Orbit.norm(cross).div(Orbit.norm(from).mul(Orbit.norm(to))).value();
        boolean behind = Orbit.dot(from, to).signum() < 0;
        Big[] plane = cross;
        if (behind && open < 1e-9) {
            plane = Orbit.minus(normal, Orbit.times(from, Orbit.dot(normal, from).div(Orbit.dot(from, from))));
        }
        if (!range) {
            return;
        }
        if (!(behind && open > 0.9e-9 && open < 1.1e-9)) {
            Big[] unit = Orbit.times(plane, Big.ONE.div(Orbit.norm(plane)));
            double limit = behind && open >= 1.1e-9 && open < 1e-7 ? 1e-2 : 1e-6;
            double off = Orbit.norm(Orbit.cross(unit, o.h)).div(Orbit.norm(o.h)).value();
            // Where the coast is nearly radial its own plane is loose; the accuracy below still binds it.
            double loose = 1e-8 * q.from.norm() * arc.departureVelocity().norm() / Orbit.norm(o.h).value();
            double tolerance = Math.max(limit, loose) + (open > 0 && !(behind && open < 1e-9) ? 1e-15 / open : 0);
            bad.require(off <= tolerance, () -> "R6: " + off + " rad from the plane of both positions: " + arc + ": " + text);
        }
        bad.require(Orbit.dot(o.h, normal).signum() > 0, () -> "R6: turns clockwise about normal: " + arc + ": " + text);
        Big seconds = Orbit.seconds(java.math.BigInteger.valueOf(q.micros));
        Orbit.State met = o.after(seconds);
        double dr = Transfers.apart(met.r(), q.to);
        double lr = 0.001 + 1e-8 * Math.max(p.r1, p.r2);
        double speed = Math.max(arc.departureVelocity().norm(), arc.arrivalVelocity().norm());
        double dv = Transfers.apart(met.v(), arc.arrivalVelocity());
        position.add(dr / lr, () -> arc + ": " + text);
        velocity.add(dv / (1e-8 * speed), () -> arc + ": " + text);
        bad.require(dr <= lr, () -> "R6: misses by " + dr + " m (limit " + lr + "): " + arc + ": " + text);
        bad.require(dv <= 1e-8 * speed, () -> "R6: arrival velocity " + dv + " m/s off (limit " + 1e-8 * speed + "): "
            + arc + ": " + text);
        if (dr <= lr) {
            // A miss of 1e-8 along the path cannot hide a whole turn, unless the turn is not quite whole.
            int made = o.period == null ? 0 : (int) seconds.div(o.period).near();
            bad.require(made == turns, () -> "R6: makes " + made + " whole turns: " + arc + ": " + text);
        }
    }

    /** Outside the range: finite velocities or none, and no exception. */
    @Test
    void outsideTheRange() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(20000), i -> {
            Random g = T.rng("lambert outside", i);
            double r = T.log(g, 1e-6, 1e18);
            Vector3 from = T.randomUnit(g).scale(r);
            Vector3 to = switch (g.nextInt(5)) {
                case 0 -> from;
                case 1 -> from.scale(T.log(g, 1e-3, 1e3));
                case 2 -> from.scale(-T.log(g, 1e-3, 1e3));
                case 3 -> from.plus(T.randomUnit(g).scale(r * 1e-12));
                default -> T.randomUnit(g).scale(T.log(g, 1e-6, 1e18));
            };
            Vector3 normal = switch (g.nextInt(3)) {
                case 0 -> from;
                case 1 -> T.randomAcross(g, from).scale(T.log(g, 1e-300, 1e300));
                default -> T.randomUnit(g);
            };
            finite(T.log(g, 1e-30, 1e40), from, to, (long) T.log(g, 1, 9.2e18), normal,
                g.nextInt(4) == 0 ? Integer.MAX_VALUE : g.nextInt(200), bad);
        });
        Vector3 a = T.v(7e6, 0, 0);
        for (long t : new long[] {1, 1000, Long.MAX_VALUE}) {
            for (int n : new int[] {0, 1, 1000, Integer.MAX_VALUE}) {
                finite(EARTH, a, T.v(0, 7e6, 0), t, T.v(0, 0, 1), n, bad);
                finite(EARTH, a, T.v(-7e6, 0, 0), t, T.v(1, 0, 0), n, bad);
                finite(EARTH, a, a, t, T.v(0, 0, 1), n, bad);
                finite(EARTH, T.v(1e300, 0, 0), T.v(0, 1e-300, 0), t, T.v(0, 0, 1e308), n, bad);
            }
        }
        bad.check("Lambert outside its range");
    }

    private static void finite(double mu, Vector3 from, Vector3 to, long micros, Vector3 normal, int turns,
                               T.Failures bad) {
        String text = new Problem(mu, from, to, micros, normal) + " with " + turns + " turns";
        try {
            for (Lambert.Arc arc : Lambert.solve(mu, from, to, micros, normal, turns)) {
                bad.require(arc.departureVelocity().isFinite() && arc.arrivalVelocity().isFinite(),
                    () -> "R6: " + arc + ": " + text);
            }
        } catch (RuntimeException e) {
            bad.add("R11: threw " + e + ": " + text);
        }
    }
}
