package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.motion.CoastCases.Case;
import spacemod.motion.CoastCases.Family;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Segment;
import spacemod.orbit.FailureReason;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** CORE-14 R1 and R3: the interface, failures and the accuracy flag. */
class CoastTest {
    private static final double MU = CoastCases.EARTH;

    private static AstroState state(long t, double x, double y, double z, double vx, double vy, double vz) {
        return new AstroState("spacemod:earth", t, new StateVector(new Vector3(x, y, z), new Vector3(vx, vy, vz)));
    }

    private static CoastResult.Success success(CoastResult result) {
        return assertInstanceOf(CoastResult.Success.class, result, result::toString);
    }

    private static FailureReason reason(CoastResult result) {
        return assertInstanceOf(CoastResult.Failure.class, result, result::toString).reason();
    }

    @Test
    void failuresAndTheirOrder() {
        AstroState good = state(0, 7e6, 0, 0, 0, 7500, 0);
        for (double mu : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertEquals(FailureReason.INVALID_INPUT, reason(Coast.of(good, mu).at(1)));
            // At its own instant the anchor is returned whatever it is, but nothing is promised.
            assertEquals(new CoastResult.Success(good, false), Coast.of(good, mu).at(0));
        }
        AstroState centre = state(0, 0, -0.0, 0, 1, 2, 3);
        assertEquals(FailureReason.INVALID_INPUT, reason(Coast.of(centre, MU).at(1)));
        assertEquals(new CoastResult.Success(centre, false), Coast.of(centre, MU).at(0));
        for (AstroState radial : List.of(state(5, 7e6, 0, 0, 100, 0, 0), state(5, 1, 2, 3, -2, -4, -6),
                state(5, 7e6, 1, 0, 0, 0, 0))) {
            assertEquals(FailureReason.UNSUPPORTED_RADIAL, reason(Coast.of(radial, MU).at(6)));
            assertEquals(FailureReason.INVALID_INPUT, reason(Coast.of(radial, -MU).at(6)));
            assertEquals(new CoastResult.Success(radial, false), Coast.of(radial, MU).at(5));
        }
        assertThrows(NullPointerException.class, () -> Coast.of(null, MU));
        assertEquals(good, Coast.of(good, MU).anchor());
    }

    /** The first instant without a state is CORE-01's, which it decides exactly, to within 1 ms. */
    @Test
    void theNearRadialRuleIsCore01s() {
        long[] found = LongStream.range(0, 600).parallel().map(i -> {
            SplittableRandom g = new SplittableRandom(i);
            Case c;
            do {
                c = CoastCases.random(g, i % 2 == 0 ? Family.NEAR_RADIAL : Family.FAST_RADIAL);
            } while (c.start().position().cross(c.start().velocity()).norm() == 0);
            Coast coast = c.coast(0);
            long sign = g.nextBoolean() ? 1 : -1;
            long good = 0;
            long bad = 1L << 60;
            if (coast.at(sign * bad) instanceof CoastResult.Success) {
                assertInstanceOf(PropagationResult.Success.class,
                        ExactPropagation.propagate(c.start(), c.mu(), sign * bad), c::toString);
                return 0;
            }
            while (bad - good > 1) {
                long mid = good + (bad - good) / 2;
                if (coast.at(sign * mid) instanceof CoastResult.Success) {
                    good = mid;
                } else {
                    bad = mid;
                }
            }
            for (long t : new long[] {bad, bad + 1000, 2 * bad + 1000, Long.MAX_VALUE}) {
                assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, reason(coast.at(sign * t)));
            }
            assertTrue(refuses(c, sign * (bad + 1000)), c::toString);
            assertTrue(bad <= 1000 || !refuses(c, sign * (bad - 1000)), c::toString);
            return 1;
        }).toArray();
        long limited = LongStream.of(found).sum();
        assertTrue(limited > 100 && limited < 600, "limited " + limited);
    }

    private static boolean refuses(Case c, long t) {
        return ExactPropagation.propagate(c.start(), c.mu(), t) instanceof PropagationResult.Failure f
                && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE;
    }

    /** One microsecond more or less from the far ends of a long counts, even where the difference overflows. */
    @Test
    void theElapsedTimeIsExactForEveryPairOfInstants() {
        double r = 7e6;
        double v = Math.sqrt(MU / r);
        long[] ends = {Long.MIN_VALUE, Long.MIN_VALUE + 1, -(1L << 62) - 3, -1, 0, 5, 1L << 53, (1L << 62) + 7,
            Long.MAX_VALUE - 1, Long.MAX_VALUE};
        for (long from : ends) {
            Coast coast = Coast.of(state(from, r, 0, 0, 0, v, 0), MU);
            CoastReference reference = new CoastReference(coast.anchor().state(), MU);
            for (long to : ends) {
                CoastResult.Success out = success(coast.at(to));
                assertEquals(to, out.state().t());
                assertTrue(out.accuracyGuaranteed());
                // 1 µs is 7.5 mm here.
                assertTrue(reference.at(from, to).positionError(out.state().state().position()) < 1e-6,
                        from + " to " + to);
            }
        }
    }

    @Test
    void theFlagFollowsTheSupportedRange() {
        double k = 1e-6; // inside and outside by this fraction
        for (int side : new int[] {-1, 1}) {
            double in = 1 + side * k;
            // Lower and upper μ; the start is far enough for the time scale.
            assertEquals(side > 0, flag(1e-2 * in, 1000, 1));
            assertEquals(side < 0, flag(2e20 * in, 1e10, 1));
            // Lower and upper distance.
            assertEquals(side > 0, flag(1e-2, 10 * in, 1));
            assertEquals(side < 0, flag(MU, 1.5e13 * in, 1));
            // A speed at periapsis of √((1 + e)·μ/r) gives eccentricity e.
            assertEquals(side < 0, flag(MU, 1e8, Math.sqrt(1 + 10 * in)));
            // A time scale of 100 s: r³ = 10⁴ μ.
            assertEquals(side > 0, flag(MU, Math.cbrt(1e4 * MU) * in, 1));
        }
    }

    /** R001 D1: accurate and guaranteed one microsecond on, where the motion is r + v·t to far below the limit. */
    @Test
    void fastNearlyRadialCoastsOfR001() {
        double[][] cases = { // μ, r, v
            {MU, 3.9266346582113164E12, -6.902506260337242E12, -4.1064715671587886E12, -289702.3356476144,
                509258.52784883353, 302970.48435294104},
            {CoastCases.MOON, 4.849633481156498E12, 0, 0, -207017.763491704, 1.038695892358186E-8, 0},
            {0.15245462309840513, 4.263153333655927E8, -3.732316842423144E7, -172929.10234294532, -530.8894282324919,
                46.47844915203428, 0.2153481826300581},
            {CoastCases.MOON, -1054028.8302695663, -1762078.8175515889, 457718.1680568474, -1.5110388773987427E11,
                -2.5260880176117264E11, 6.561774469193067E10}};
        for (double[] c : cases) {
            AstroState anchor = state(0, c[1], c[2], c[3], c[4], c[5], c[6]);
            CoastResult.Success out = success(Coast.of(anchor, c[0]).at(1));
            assertTrue(out.accuracyGuaranteed());
            assertTrue(fromLine(anchor.state(), 1, out.state().state().position())
                    <= 1e-15 * anchor.state().position().norm(), out::toString);
        }
        // The last instants with a state, from the report's separate calculations.
        double[][] ends = {{1, 23426147342429.67}, {2, 803020147659.74}};
        for (double[] end : ends) {
            double[] c = cases[(int) end[0]];
            Coast coast = Coast.of(state(0, c[1], c[2], c[3], c[4], c[5], c[6]), c[0]);
            success(coast.at((long) end[1] - 1000));
            assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, reason(coast.at((long) end[1] + 1000)));
        }
    }

    /** The distance of {@code p} from r + v·t, in metres. */
    private static double fromLine(StateVector s, long micros, Vector3 p) {
        double[] r = {s.position().x(), s.position().y(), s.position().z()};
        double[] v = {s.velocity().x(), s.velocity().y(), s.velocity().z()};
        double[] q = {p.x(), p.y(), p.z()};
        BigDecimal t = new BigDecimal(micros).movePointLeft(6);
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double d = new BigDecimal(q[i]).subtract(new BigDecimal(r[i]))
                    .subtract(new BigDecimal(v[i]).multiply(t), new MathContext(60)).doubleValue();
            sum = Math.hypot(sum, d);
        }
        return sum;
    }

    /** No speed is too high for a supported coast (R3), up to those whose square is not a double. */
    @Test
    void anySpeedIsSupported() {
        double r = 7e6;
        for (double v = 1e10; v < 1e290; v *= 1e7) {
            for (int side : new int[] {-1, 1}) {
                // Eccentricity just inside and just outside 10: e² - 1 = (r·v·across/μ)².
                for (double e : new double[] {1, 9.999, 10.001, 1e5}) {
                    double across = Math.max(1e-300, Math.sqrt(e * e - 1) * (MU / r / v));
                    AstroState anchor = state(0, 0, r, 0, across, side * v, 0);
                    Coast coast = Coast.of(anchor, MU);
                    String what = "v " + side * v + " e " + e;
                    assertEquals(e < 10, success(coast.at(0)).accuracyGuaranteed(), what);
                    // The centre is r/v away, which is less than a microsecond.
                    CoastResult.Success away = success(coast.at(-side * -1L));
                    assertEquals(e < 10, away.accuracyGuaranteed(), what);
                    if (v > 1e16) {
                        assertTrue(fromLine(anchor.state(), side, away.state().state().position()) <= 1e-15 * v, what);
                    }
                    assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, reason(coast.at(-side * 1_000_000L)), what);
                }
            }
        }
    }

    /** R001 D3. */
    @Test
    void nothingIsPromisedWhenTheEccentricityOverflows() {
        for (Vector3 v : List.of(new Vector3(0, 1e200, 0), new Vector3(0, 0, -Double.MAX_VALUE),
                new Vector3(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE), new Vector3(1e308, 1e-100, 0))) {
            Coast coast = Coast.of(new AstroState("b", 3, new StateVector(new Vector3(7e6, 0, 0), v)), MU);
            assertEquals(new CoastResult.Success(coast.anchor(), false), coast.at(3));
            for (long t : new long[] {2, 4, Long.MAX_VALUE}) {
                assertTrue(!(coast.at(t) instanceof CoastResult.Success s) || !s.accuracyGuaranteed());
            }
        }
    }

    /** R9 and R001 D4: compilers and IDEs see it. */
    @Test
    @SuppressWarnings("deprecation")
    void whatRemainsOfHopsIsDeprecated() throws ReflectiveOperationException {
        assertTrue(HopCoast.class.isAnnotationPresent(Deprecated.class));
        assertTrue(KeplerCoast.class.getField("HOP_MICROS").isAnnotationPresent(Deprecated.class));
        assertTrue(Segment.Cause.class.getField("REANCHOR").isAnnotationPresent(Deprecated.class));
    }

    /** The flag at several instants, all of which must agree, of a start at an apsis at {@code r}. */
    private static boolean flag(double mu, double r, double circularSpeeds) {
        Coast coast = Coast.of(state(0, 0, r, 0, circularSpeeds * Math.sqrt(mu / r), 0, 0), mu);
        boolean first = success(coast.at(0)).accuracyGuaranteed();
        for (long t : new long[] {1, -1, 2_592_000_000_001L, 1L << 62, Long.MIN_VALUE}) {
            assertEquals(first, success(coast.at(t)).accuracyGuaranteed());
        }
        return first;
    }

    /** Nothing throws or runs long, whatever the doubles; a success is finite. */
    @Test
    void anyDoublesAreAccepted() {
        double[] odd = {0, -0.0, Double.MIN_VALUE, -1e-300, 1e-160, 1e-20, 1, -7e6, 1e13, 1e100, -1e160, 1e300,
            Double.MAX_VALUE};
        SplittableRandom g = new SplittableRandom(4);
        int[] outcomes = new int[2];
        for (int i = 0; i < 200_000; i++) {
            double[] x = new double[7];
            for (int j = 0; j < 7; j++) {
                x[j] = g.nextInt(3) == 0 ? odd[g.nextInt(odd.length)]
                        : (g.nextBoolean() ? 1 : -1) * CoastCases.logUniform(g, 1e-30, 1e30);
            }
            Coast coast = Coast.of(state(0, x[0], x[1], x[2], x[3], x[4], x[5]), Math.abs(x[6]));
            for (long t : new long[] {1, g.nextLong(), Long.MIN_VALUE}) {
                outcomes[coast.at(t) instanceof CoastResult.Success ? 1 : 0]++;
            }
        }
        assertTrue(outcomes[0] > 1000 && outcomes[1] > 1000);
    }

    /** More revolutions than any arithmetic here can count: a failure that says so, not a wrong state. */
    @Test
    void uncountableRevolutionsAreRefused() {
        double r = 1e-20;
        Coast coast = Coast.of(state(0, r, 0, 0, 0, Math.sqrt(1e20 / r), 0), 1e20);
        assertEquals(FailureReason.NUMERICAL_FAILURE, reason(coast.at(Long.MAX_VALUE)));
    }

    /** Far beyond the supported range the motion is still the right one where doubles can hold it. */
    @Test
    void scalingDoesNotMatter() {
        SplittableRandom g = new SplittableRandom(8);
        for (int i = 0; i < 200; i++) {
            Case c = CoastCases.random(g, Family.ORDINARY);
            // Lengths by 2^(2k) and times by 2^(3k): the same μ and the same shape.
            int k = g.nextInt(-12, 90);
            StateVector s = c.start();
            StateVector big = new StateVector(s.position().scale(Math.scalb(1.0, 2 * k)),
                    s.velocity().scale(Math.scalb(1.0, -k)));
            StateVector end = success(Coast.of(new AstroState("b", 0, big), c.mu()).at(1_000_000L << 20)).state()
                    .state();
            CoastReference ref = new CoastReference(big, c.mu()).at(0, 1_000_000L << 20);
            double far = Math.max(big.position().norm(), ref.distance());
            assertTrue(ref.positionError(end.position()) <= 1e-14 * far, () -> c + " " + k);
        }
    }

    @Test
    void theAnswerDependsOnTheArgumentsOnly() {
        SplittableRandom g = new SplittableRandom(6);
        Case[] cases = new Case[200];
        long[] times = new long[cases.length];
        for (int i = 0; i < cases.length; i++) {
            cases[i] = CoastCases.random(g, Family.values()[i % Family.values().length]);
            times[i] = CoastCases.elapsed(g, cases[i]);
        }
        List<Coast> shared = IntStream.range(0, cases.length).mapToObj(i -> cases[i].coast(3)).toList();
        List<CoastResult> once = IntStream.range(0, cases.length).mapToObj(i -> shared.get(i).at(times[i])).toList();
        IntStream.range(0, 200_000).parallel().forEach(k -> {
            int i = (int) (k * 7919L % cases.length);
            Coast coast = k % 5 == 0 ? cases[i].coast(3) : shared.get(i);
            coast.at(k);
            assertEquals(once.get(i), coast.at(times[i]));
        });
    }

    @Test
    void theAnchorIsNotRoundedOnTheWay() {
        // One ulp in the start is seen a century later.
        AstroState a = state(0, 7e6, 0, 0, 0, 7500, 0);
        AstroState b = state(0, 7e6, 0, 0, 0, Math.nextUp(7500.0), 0);
        long t = 100 * CoastCases.YEAR;
        assertNotEquals(success(Coast.of(a, MU).at(t)).state(), success(Coast.of(b, MU).at(t)).state());
    }
}
