package task001;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.orbit.FailureReason;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Failure behaviour and precedence (contract steps 1, 2, 5) and result validity: invalid
 * inputs fail explicitly with a message naming the input, finite inputs are never invalid for
 * their magnitude, and no input whatsoever yields a silently invalid state.
 */
class InvalidInputTest {

    static final double[] R = {7_000_000, 0, 0};
    static final double[] V = {0, 7546.053290107542, 0};
    static final double MU = 3.986004418e14;

    static PropagationResult run(double[] in) {
        StateVector s = new StateVector(new Vector3(in[0], in[1], in[2]), new Vector3(in[3], in[4], in[5]));
        return Engines.standard().propagate(s, in[6], in[7]);
    }

    static double[] base(double dt) {
        return new double[] {R[0], R[1], R[2], V[0], V[1], V[2], MU, dt};
    }

    static final String[] NAMES = {"x", "y", "z", "vx", "vy", "vz", "mu", "dt"};

    /** Words by which a failure message may name each input (suite.md, ambiguity A4). */
    static final String[][] WORDS = {
        {"position", "r0", "r\u2080", "r="}, {"velocity", "v0", "v\u2080", "v="},
        {"mu", "\u03bc", "gravitational"}, {"duration", "dt", "\u03b4t", "time"}
    };

    /** The message of an INVALID_INPUT failure names the offending input (contract, precedence 1). */
    static void namesInput(PropagationResult.Failure f, int input, String context) {
        String[] words = WORDS[input < 3 ? 0 : input < 6 ? 1 : input == 6 ? 2 : 3];
        String m = f.message().toLowerCase(java.util.Locale.ROOT);
        assertTrue(java.util.Arrays.stream(words).anyMatch(m::contains),
                context + ": message does not name the offending input (" + java.util.Arrays.toString(words) + "): " + f.message());
    }

    /** Each of the 8 inputs set to NaN, +Inf and -Inf, with zero and non-zero durations. */
    @TestFactory
    Stream<DynamicTest> nonFinite() {
        List<DynamicTest> t = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
                for (double dt : new double[] {1000.0, -1000.0, 0.0}) {
                    if (i == 7 && dt != 1000.0) {
                        continue;
                    }
                    double[] in = base(dt);
                    in[i] = bad;
                    final int idx = i;
                    t.add(DynamicTest.dynamicTest(NAMES[i] + "=" + bad + " dt=" + in[7], () ->
                            namesInput(Checks.failure(run(in), FailureReason.INVALID_INPUT, NAMES[idx] + "=" + bad), idx,
                                    NAMES[idx] + "=" + bad)));
                }
            }
        }
        return t.stream();
    }

    @TestFactory
    Stream<DynamicTest> nonPositiveMu() {
        return Stream.of(0.0, -0.0, -Double.MIN_VALUE, -1.0, -MU, -Double.MAX_VALUE).flatMap(mu ->
                Stream.of(1000.0, 0.0).map(dt -> DynamicTest.dynamicTest("mu=" + mu + " dt=" + dt, () -> {
                    double[] in = base(dt);
                    in[6] = mu;
                    namesInput(Checks.failure(run(in), FailureReason.INVALID_INPUT, "mu=" + mu), 6, "mu=" + mu);
                })));
    }

    @TestFactory
    Stream<DynamicTest> zeroPosition() {
        double[][] vs = {{0, 7546, 0}, {1, 2, 3}, {0, 0, 0}};
        double[][] rs = {{0, 0, 0}, {-0.0, 0.0, -0.0}};
        List<DynamicTest> t = new ArrayList<>();
        for (double[] r : rs) {
            for (double[] v : vs) {
                for (double dt : new double[] {1000.0, 0.0}) {
                    double[] in = {r[0], r[1], r[2], v[0], v[1], v[2], MU, dt};
                    t.add(DynamicTest.dynamicTest("r=" + java.util.Arrays.toString(r) + " v=" + java.util.Arrays.toString(v)
                            + " dt=" + dt, () -> namesInput(Checks.failure(run(in), FailureReason.INVALID_INPUT, "zero position"), 0,
                                    "zero position")));
                }
            }
        }
        return t.stream();
    }

    // ------------------------------------------------------------------ fuzz

    static final double[] POOL = {
        0.0, -0.0, Double.MIN_VALUE, -Double.MIN_VALUE, 1e-300, -1e-300, 1e-150, -1e-150, 1e-20, 1.0, -1.0,
        7e6, -7e6, 1e20, -1e20, 1e150, -1e150, 1e300, -1e300, Double.MAX_VALUE, -Double.MAX_VALUE,
        Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY
    };

    static double pick(SplittableRandom rnd) {
        if (rnd.nextInt(3) == 0) {
            return POOL[rnd.nextInt(POOL.length)];
        }
        double mag = Math.pow(10, rnd.nextDouble(-30, 30));
        return rnd.nextBoolean() ? mag : -mag;
    }

    static boolean radialExactly(double[] in) {
        BigDecimal[] h = Accuracy.h(new double[] {in[0], in[1], in[2]}, new double[] {in[3], in[4], in[5]});
        return h[0].signum() == 0 && h[1].signum() == 0 && h[2].signum() == 0;
    }

    static boolean moderate(double x) {
        double a = Math.abs(x);
        return a == 0 || (a >= 1e-100 && a <= 1e100);
    }

    /**
     * 30000 seeded random inputs including extreme magnitudes, signed zeros, subnormals
     * and non-finite values. Every call returns a result without throwing. Invalid inputs
     * fail as INVALID_INPUT; finite inputs never do, whatever their magnitude (P5). Exactly
     * radial valid inputs fail as UNSUPPORTED_RADIAL, others never do (P4). Zero durations
     * return the input bit for bit. Every failure carries the failure diagnostics. Every
     * success satisfies result validity (P7, k = 16) and reports accuracyGuaranteed false when
     * the input is clearly outside the supported range. Inputs clearly inside the range
     * either succeed or fail with UNSUPPORTED_MIN_DISTANCE (precedence step 5).
     */
    @Test
    void neverSilentlyInvalid() {
        SplittableRandom rnd = new SplittableRandom(20261213L);
        List<String> problems = new ArrayList<>();
        int successes = 0;
        for (int n = 0; n < 30000 && problems.size() < 20; n++) {
            double[] in = new double[8];
            for (int i = 0; i < 8; i++) {
                in[i] = pick(rnd);
            }
            if (rnd.nextInt(4) == 0) {
                in[6] = Math.abs(in[6]);
            }
            if (rnd.nextInt(20) == 0) {
                in[7] = rnd.nextBoolean() ? 0.0 : -0.0;
            }
            String p = contractProblem(in);
            if (p != null) {
                problems.add(java.util.Arrays.toString(in) + " " + p);
            } else if (LAST_SUCCESS.get()) {
                successes++;
            }
        }
        assertTrue(problems.isEmpty(), problems.size() + " problems (first 20):\n" + String.join("\n", problems));
        assertTrue(successes > 1000, "fuzz produced too few successes to be meaningful: " + successes);
    }

    static final ThreadLocal<Boolean> LAST_SUCCESS = ThreadLocal.withInitial(() -> false);

    /** All contract rules that can be decided without a reference solution; null if none is broken. */
    static String contractProblem(double[] in) {
        LAST_SUCCESS.set(false);
        PropagationResult r;
        try {
            r = run(in);
        } catch (RuntimeException e) {
            return "threw " + e;
        }
        if (r == null) {
            return "returned null";
        }
        boolean nonFinite = IntStream.range(0, 8).anyMatch(i -> !Double.isFinite(in[i]));
        boolean invalid = nonFinite || !(in[6] > 0) || (in[0] == 0 && in[1] == 0 && in[2] == 0);
        try {
            if (r instanceof PropagationResult.Failure f) {
                if (f.reason() == null || f.message() == null || f.message().isBlank()) {
                    return "failure without reason or message";
                }
                Checks.failureDiagnostics(f, "failure");
            }
            if (invalid) {
                return r instanceof PropagationResult.Failure f && f.reason() == FailureReason.INVALID_INPUT ? null
                        : "invalid but got " + Accuracy.describe(r);
            }
            if (r instanceof PropagationResult.Failure f && f.reason() == FailureReason.INVALID_INPUT) {
                return "finite valid input rejected as INVALID_INPUT: " + f.message();
            }
            if (radialExactly(in)) {
                return r instanceof PropagationResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_RADIAL ? null
                        : "exactly radial but got " + Accuracy.describe(r);
            }
            if (r instanceof PropagationResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_RADIAL) {
                return "not exactly radial (r x v != 0) but UNSUPPORTED_RADIAL";
            }
            double[] r0 = {in[0], in[1], in[2]};
            double[] v0 = {in[3], in[4], in[5]};
            if (in[7] == 0) {
                if (!(r instanceof PropagationResult.Success s)) {
                    return "zero duration must succeed: " + Accuracy.describe(r);
                }
                if (!ZeroAndTinyDurationTest.sameBits(s, in)) {
                    return "zero duration did not return the input bit for bit: " + Accuracy.describe(r);
                }
            }
            double e = Accuracy.eccentricity(r0, v0, in[6]);
            if (r instanceof PropagationResult.Success s) {
                LAST_SUCCESS.set(true);
                String p = Checks.validity(r0, v0, in[6], in[7], SolverSettings.DEFAULT.minimumDistanceFraction(), s);
                if (p != null) {
                    return "silently invalid success: " + p;
                }
                if (Checks.clearlyOutside(r0, in[6], e, in[7]) && Checks.accuracyGuaranteed(s.diagnostics())) {
                    return "accuracyGuaranteed true outside the supported range (e=" + e + ")";
                }
            } else if (Checks.clearlyInside(r0, in[6], e, in[7])
                    && ((PropagationResult.Failure) r).reason() != FailureReason.UNSUPPORTED_MIN_DISTANCE) {
                return "inside the supported range but " + Accuracy.describe(r);
            }
        } catch (AssertionError ae) {
            return ae.getMessage();
        }
        return null;
    }

    /**
     * A valid, extreme, almost radial input whose span passes through the centre (found while
     * evaluating suite v0 with mutant engines). It must fail explicitly or return a valid state.
     */
    @Test
    void nearRadialCrossingRegression() {
        double[] in = {-1.5236051892818953E-25, 1.0, 1.6511528514939858E-29, 4.968893576148015E-5, 4.805142287232944E13,
            1.4555927075245394E-15, 4286.383933780526, -5.626184777000839E-13};
        String p = contractProblem(in);
        assertTrue(p == null, java.util.Arrays.toString(in) + ": " + p);
    }

    /**
     * 20 000 seeded, almost radial states (transverse speed 1e-30 to 1e-1 of the radial speed)
     * over spans that reach or cross the centre, across wide scales. Each must satisfy every
     * rule of contractProblem: in particular, inside the range only success or
     * UNSUPPORTED_MIN_DISTANCE, and a success must be valid.
     */
    @Test
    void nearRadialCrossingFuzz() {
        SplittableRandom rnd = new SplittableRandom(4242L);
        List<String> problems = new ArrayList<>();
        for (int n = 0; n < 20000 && problems.size() < 20; n++) {
            double r = Math.pow(10, rnd.nextDouble(-3, 9));
            double v = Math.pow(10, rnd.nextDouble(-2, 14));
            double mu = Math.pow(10, rnd.nextDouble(-2, 21));
            double th = rnd.nextDouble(0, Math.PI), ph = rnd.nextDouble(0, 2 * Math.PI);
            double[] u = {Math.sin(th) * Math.cos(ph), Math.sin(th) * Math.sin(ph), Math.cos(th)};
            double[] w = {-Math.sin(ph), Math.cos(ph), 0};
            double tr = Math.pow(10, rnd.nextDouble(-30, -1));
            double sgn = rnd.nextBoolean() ? 1 : -1;
            double[] in = new double[8];
            for (int i = 0; i < 3; i++) {
                in[i] = r * u[i];
                in[3 + i] = v * (sgn * u[i] + tr * w[i]);
            }
            in[6] = mu;
            // span in the direction that heads towards the centre, reaching 0.5 to 3 times the infall time r/v
            in[7] = -sgn * rnd.nextDouble(0.5, 3) * r / v;
            String p = contractProblem(in);
            if (p != null) {
                problems.add(java.util.Arrays.toString(in) + " " + p);
            }
        }
        assertTrue(problems.isEmpty(), problems.size() + " problems (first 20):\n" + String.join("\n", problems));
    }

    /** Magnitudes whose squares overflow must not produce a success with a non-finite or garbage state. */
    @Test
    void overflowingMagnitudes() {
        double[][] ins = {
            {1e200, 0, 0, 0, 1e200, 0, 1e300, 1.0},
            {1e-200, 0, 0, 0, 1e-200, 0, 1e-300, 1.0},
            {1e300, 1e300, 0, 0, 1e-300, 0, MU, 1e10},
            {7e6, 0, 0, 0, 1e300, 0, MU, 1e10},
            {7e6, 0, 0, 0, 7546, 0, Double.MAX_VALUE, 1.0},
            {7e6, 0, 0, 0, 7546, 0, MU, Double.MAX_VALUE},
            {7e6, 0, 0, 0, 7546, 0, MU, -Double.MAX_VALUE},
        };
        for (double[] in : ins) {
            PropagationResult r = assertDoesNotThrow(() -> run(in), java.util.Arrays.toString(in));
            assertNotNull(r);
            String p = contractProblem(in);
            if (p != null) {
                fail(java.util.Arrays.toString(in) + ": " + p);
            }
        }
    }
}
