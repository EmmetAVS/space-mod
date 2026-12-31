package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.DoubleAccumulator;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R6, with the reference cases of the spec. */
class LambertTest {
    private static final Vector3 NORTH = new Vector3(0, 0, 1);
    private static final Vector3 L1_FROM = new Vector3(15945340, 0, 0);
    private static final Vector3 L1_TO = new Vector3(12214838.99, 10249467.31, 0);
    private static final Vector3 L3_FROM = new Vector3(7000000, 0, 0);
    private static final Vector3 L3_TO = new Vector3(-4000000, 6000000, 1000000);

    private static void reference(Vector3 from, Vector3 to, double seconds, Vector3 normal,
            int turns, double[]... expected) {
        List<Lambert.Arc> arcs = Lambert.solve(Fixtures.EARTH, from, to,
                Math.round(seconds * 1e6), normal, turns);
        assertEquals(expected.length, arcs.size());
        for (int i = 0; i < expected.length; i++) {
            double[] e = expected[i];
            assertVector(new Vector3(e[0], e[1], e[2]), arcs.get(i).departureVelocity());
            assertVector(new Vector3(e[3], e[4], e[5]), arcs.get(i).arrivalVelocity());
        }
    }

    private static void assertVector(Vector3 expected, Vector3 actual) {
        assertTrue(expected.minus(actual).norm() <= 1e-5, () -> expected + " but " + actual);
    }

    @Test
    void referenceCases() {
        reference(L1_FROM, L1_TO, 4560, NORTH, 0,
                new double[] {2058.913317, 2915.964343, 0, -3451.564811, 910.314266, 0});
        reference(L1_FROM, L1_TO, 4560, new Vector3(0, 0, -1), 0,
                new double[] {-3811.157955, -2003.853998, 0, 4207.568833, 914.723961, 0});
        reference(L3_FROM, L3_TO, 1500, NORTH, 0, new double[] {-2486.536219, 8246.147232,
                1374.357872, -8177.711477, -2164.190440, -360.698407});
        reference(L3_FROM, L3_TO, 21600, NORTH, 2,
                new double[] {5158.503841, 6260.861504, 1043.476917, -2337.312679, -7450.538613,
                    -1241.756436},
                new double[] {-2300.061263, 8190.902903, 1365.150484, -8029.621196, -2289.648286,
                    -381.608048});
        reference(L3_FROM, L3_TO, 600, NORTH, 0, new double[] {-15359.841292, 12812.438876,
                2135.406479, -19022.709037, 6112.295523, 1018.715920});
        reference(new Vector3(7000000, 0, 0), new Vector3(-9000000, 0, 0), 3600, NORTH, 0,
                new double[] {60.815878, 8003.798116, 0, 60.815878, -6225.176312, 0});
    }

    /**
     * Verification report R001, F2: coasts of 50 periods just short of a whole turn, between
     * positions about 0.5° apart, which missed by up to 1.12 times R6's limit. The differences of
     * two nearly equal distances and directions had lost digits.
     */
    @Test
    void coastsJustShortOfAWholeTurnArrive() {
        arrives(5.979789853463628E15,
                new Vector3(6570413.327085969, 2328387.7327949307, -4272544.1252572825),
                new Vector3(6571047.881676195, 2328809.5891506537, -4271320.657924873),
                94871551211L, new Vector3(-1.507083447876955E-27, 1.5094240512045736E-27,
                        1.5259456286961695E-26));
        arrives(4.902800118E12,
                new Vector3(-1248471.8451072979, 1623834.0278749045, -1036817.3536978228),
                new Vector3(-1248151.6209760476, 1624082.0744090385, -1036814.3853160426),
                493233762880L, new Vector3(0.020312922098370212, -0.6159098392645543,
                        0.787554731490413));
        arrives(4.902800118E12,
                new Vector3(-515168.1092041624, -1427930.3713207743, 1018276.96607567),
                new Vector3(-515288.9966588378, -1428073.7126979027, 1018014.7469819384),
                350405087465L, new Vector3(-0.07238088464207748, -0.4437900004473629,
                        0.8932029125799802));
    }

    /** The one coast without whole turns arrives, well within R6's limit on position. */
    private static void arrives(double mu, Vector3 from, Vector3 to, long micros,
            Vector3 normal) {
        Lambert.Arc arc = Lambert.solve(mu, from, to, micros, normal, 0).get(0);
        double miss = HighPrecision.of(new StateVector(from, arc.departureVelocity()))
                .after(mu, micros).positionOff(to).norm();
        double limit = 0.001 + 1e-8 * Math.max(from.norm(), to.norm());
        assertTrue(miss <= limit / 10, () -> "miss " + miss + " m, limit " + limit);
    }

    /** Vallado, example 7-5, with its own μ: agrees with the printed digits. */
    @Test
    void thePublishedExample() {
        Lambert.Arc arc = Lambert.solve(3.986004418e14, L1_FROM, L1_TO, 4_560_000_000L, NORTH, 0)
                .get(0);
        assertEquals(2058.913, arc.departureVelocity().x(), 1e-3);
        assertEquals(2915.965, arc.departureVelocity().y(), 1e-3);
        assertEquals(-3451.565, arc.arrivalVelocity().x(), 1e-3);
        assertEquals(910.315, arc.arrivalVelocity().y(), 1e-3);
    }

    @Test
    void argumentsThatAreNotAllowed() {
        Vector3 nan = new Vector3(Double.NaN, 0, 0);
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(0, L1_FROM, L1_TO, 1, NORTH, 0));
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(Double.NaN, L1_FROM, L1_TO, 1, NORTH, 0));
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(1, L1_FROM, L1_TO, 0, NORTH, 0));
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(1, L1_FROM, L1_TO, 1, NORTH, -1));
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(1, Vector3.ZERO, L1_TO, 1, NORTH, 0));
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(1, L1_FROM, Vector3.ZERO, 1, NORTH, 0));
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(1, L1_FROM, L1_TO, 1, Vector3.ZERO, 0));
        assertThrows(IllegalArgumentException.class,
                () -> Lambert.solve(1, nan, L1_TO, 1, NORTH, 0));
        assertThrows(NullPointerException.class,
                () -> Lambert.solve(1, null, L1_TO, 1, NORTH, 0));
    }

    @Test
    void outsideTheRangeTheAnswerIsFiniteAndReturns() {
        Vector3[] positions = {L1_FROM, L1_FROM.scale(1e-300), L1_FROM.scale(1e290),
            L1_FROM.scale(2), L1_FROM.scale(-1), new Vector3(0, 0, 1e7)};
        for (Vector3 from : positions) {
            for (Vector3 to : positions) {
                for (long micros : new long[] {1, 1_000_000_000L, Long.MAX_VALUE}) {
                    for (int turns : new int[] {0, 1, 1000, Integer.MAX_VALUE}) {
                        for (double mu : new double[] {Double.MIN_VALUE, Fixtures.EARTH,
                            Double.MAX_VALUE}) {
                            for (Lambert.Arc arc : Lambert.solve(mu, from, to, micros, NORTH,
                                    turns)) {
                                assertTrue(arc.departureVelocity().isFinite()
                                        && arc.arrivalVelocity().isFinite());
                            }
                        }
                    }
                }
            }
        }
    }

    /** One random transfer in R6's range, flown; returns false if it fell outside. */
    private static boolean fly(Random random, List<String> problems, DoubleAccumulator worst,
            LongAdder multi) {
        double mu = random.nextInt(3) == 0 ? Fixtures.logUniform(random, 1e-2, 2e20)
                : Fixtures.mu(Fixtures.BODIES[random.nextInt(3)]);
        double least = Math.max(10, Math.cbrt(100.0 * 100 * mu));
        double r1 = Fixtures.logUniform(random, least,
                random.nextBoolean() ? Math.min(1e13, 10 * least) : 1e13);
        double r2 = r1 * Fixtures.logUniform(random, 0.01, 100);
        if (r2 < least || r2 > 1.5e13) {
            return false;
        }
        double degrees = switch (random.nextInt(6)) {
            case 0 -> Fixtures.logUniform(random, 0.01, 5);
            case 1 -> 360 - Fixtures.logUniform(random, 0.01, 5);
            case 2 -> 180 + (random.nextBoolean() ? 1 : -1)
                    * Fixtures.logUniform(random, 1e-9, 5);
            case 3 -> 180;
            default -> 0.01 + 359.98 * random.nextDouble();
        };
        double angle = Math.toRadians(degrees);
        Vector3 h = Fixtures.direction(random);
        Vector3 e1 = NodeAxes.unit(h.cross(Fixtures.direction(random)));
        Vector3 e2 = h.cross(e1);
        Vector3 tilted = NodeAxes.unit(h.cross(Fixtures.direction(random)));
        double tilt = Math.toRadians(88.9 * random.nextDouble());
        Vector3 normal = h.scale(Math.cos(tilt)).plus(tilted.scale(Math.sin(tilt)));
        Vector3 from = e1.scale(r1);
        Vector3 to = e1.scale(r2 * Math.cos(angle)).plus(e2.scale(r2 * Math.sin(angle)));
        // With opposite positions the plane is the one nearest to the normal given.
        if (degrees == 180) {
            normal = h;
            to = e1.scale(-r2);
        }
        double radius = (r1 + r2) / 2;
        double period = 2 * Math.PI * Math.sqrt(radius / mu) * radius;
        double periods = Fixtures.logUniform(random, 0.02, 50);
        long micros = Math.round(periods * period * 1e6);
        if (micros <= 0 || micros == Long.MAX_VALUE) {
            return false;
        }
        int turns = random.nextInt(3) == 0 ? 0
                : (int) (random.nextDouble() * (periods * 3 + 2));
        List<Lambert.Arc> arcs = Lambert.solve(mu, from, to, micros, normal, turns);
        String what = "mu=" + mu + " from=" + from + " to=" + to + " micros=" + micros
                + " normal=" + normal + " turns=" + turns + " degrees=" + degrees;
        if (turns == 0) {
            if (arcs.size() != 1) {
                problems.add(arcs.size() + " solutions without turns " + what);
                return true;
            }
        } else {
            double seconds = micros / 1e6;
            double shortest = shortest(mu, from, to, degrees > 180, turns);
            if (seconds > shortest * (1 + 2e-6) && arcs.size() != 2
                    || seconds < shortest * (1 - 2e-6) && !arcs.isEmpty()) {
                problems.add(arcs.size() + " solutions, " + seconds / shortest
                        + " of the shortest time " + what);
                return true;
            }
            multi.add(arcs.size());
        }
        boolean flown = false;
        double previous = 0;
        for (Lambert.Arc arc : arcs) {
            Vector3 v1 = arc.departureVelocity();
            if (v1.norm() < previous) {
                problems.add("order " + what);
            }
            previous = v1.norm();
            // Anticlockwise about the normal.
            if (!(from.cross(v1).dot(normal) > 0)) {
                problems.add("direction " + what);
            }
            Coast coast = Coast.of(new AstroState("b", 0, new StateVector(from, v1)), mu);
            if (!(coast.at(micros) instanceof CoastResult.Success s) || !s.accuracyGuaranteed()) {
                continue;
            }
            StateVector there = s.state().state();
            double position = there.position().minus(to).norm()
                    / (0.001 + 1e-8 * Math.max(r1, r2));
            double velocity = there.velocity().minus(arc.arrivalVelocity()).norm()
                    / (1e-8 * Math.max(v1.norm(), arc.arrivalVelocity().norm()));
            worst.accumulate(Math.max(position, velocity));
            if (position > 1 || velocity > 1) {
                problems.add("miss " + position + " " + velocity + " " + what);
            }
            flown = true;
        }
        return flown || turns > 0;
    }

    /**
     * The shortest time with whole turns, from Lagrange's form of the time of flight over ellipses
     * of every size, which shares nothing with the solver.
     */
    private static double shortest(double mu, Vector3 from, Vector3 to, boolean longWay,
            int turns) {
        double c = to.minus(from).norm();
        double s = (from.norm() + to.norm() + c) / 2;
        double best = Double.POSITIVE_INFINITY;
        for (boolean far : new boolean[] {false, true}) {
            DoubleUnaryOperator time = u -> {
                double a = s / 2 * (1 + Math.exp(u));
                double alpha = 2 * Math.asin(Math.min(1, Math.sqrt(s / (2 * a))));
                double beta = 2 * Math.asin(Math.min(1, Math.sqrt(Math.max(0, s - c) / (2 * a))));
                alpha = far ? 2 * Math.PI - alpha : alpha;
                beta = longWay ? -beta : beta;
                return Math.sqrt(a / mu) * a * (2 * Math.PI * turns + (alpha - Math.sin(alpha))
                        - (beta - Math.sin(beta)));
            };
            double low = -36;
            double high = 10;
            double at = low;
            for (int i = 0; i <= 460; i++) {
                double u = low + i * 0.1;
                if (time.applyAsDouble(u) < time.applyAsDouble(at)) {
                    at = u;
                }
            }
            double a = Math.max(low, at - 0.1);
            double b = at + 0.1;
            for (int i = 0; i < 80; i++) {
                double third = (b - a) / 3;
                if (time.applyAsDouble(a + third) < time.applyAsDouble(b - third)) {
                    b -= third;
                } else {
                    a += third;
                }
            }
            best = Math.min(best, time.applyAsDouble((a + b) / 2));
        }
        return best;
    }

    private static void sweep(int draws, long seed) {
        List<String> problems = new CopyOnWriteArrayList<>();
        DoubleAccumulator worst = new DoubleAccumulator(Math::max, 0);
        LongAdder multi = new LongAdder();
        long flown = IntStream.range(0, draws).parallel()
                .filter(i -> fly(new Random(seed * 1_000_003 + i), problems, worst, multi))
                .count();
        System.out.printf("lambert: %d transfers (%d solutions with turns), %d problems, worst "
                + "%.3g of the limit%n", flown, multi.sum(), problems.size(), worst.get());
        assertTrue(flown > draws / 3);
        assertTrue(multi.sum() > draws / 20);
        assertTrue(problems.isEmpty(), () -> problems.size() + " problems, first: "
                + problems.subList(0, Math.min(4, problems.size())));
    }

    @Test
    void everyTransferInRangeArrives() {
        sweep(20_000, 1);
    }

    @Test
    @Tag("slow")
    void everyTransferInRangeArrivesInALongSweep() {
        sweep(2_000_000, 2);
    }
}
