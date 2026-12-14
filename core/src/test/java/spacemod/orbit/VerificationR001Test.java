package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import spacemod.orbit.baseline.Rk4Fall;

/**
 * Regressions for the defects disclosed in verification report R001 (CORE-01, candidate C1).
 * Inputs are the report's; D3's expected states are its 80-digit values.
 */
class VerificationR001Test {

    private static final String[] FIXTURES = {"spec_cases.csv", "rotated_cases.csv",
            "near_one.csv", "long.csv", "envelope.csv"};

    private final KeplerPropagator propagator = new KeplerPropagator();

    private static StateVector state(double rx, double ry, double rz, double vx, double vy,
            double vz) {
        return new StateVector(new Vector3(rx, ry, rz), new Vector3(vx, vy, vz));
    }

    private static PropagationResult.Success success(PropagationResult result) {
        return assertInstanceOf(PropagationResult.Success.class, result, result::toString);
    }

    /** D1: the count of skipped revolutions is never negative, and does not depend on sign. */
    @Test
    void revolutionsSkippedIsACount() {
        double mu = 398600441800000.0;
        StateVector circular = state(7000000.0, 0.0, 0.0, 0.0, 7546.053290107542, 0.0);
        double span = 100 * 5828.516637686015;
        long forward = success(propagator.propagate(circular, mu, span)).diagnostics()
                .revolutionsSkipped();
        long backward = success(propagator.propagate(circular, mu, -span)).diagnostics()
                .revolutionsSkipped();
        assertEquals(100L, forward);
        assertEquals(100L, backward);
        for (String name : FIXTURES) {
            for (ReferenceFixtures.Case c : ReferenceFixtures.load(name)) {
                PropagationResult result =
                        propagator.propagate(c.initial(), c.mu(), -Math.abs(c.dt()));
                assertTrue(result.diagnostics().revolutionsSkipped() >= 0, c.id());
            }
        }
    }

    /** D2: a span too short to move the object succeeds and leaves the state where it was. */
    @Test
    void negligibleDurationsSucceed() {
        List<String> failures = new ArrayList<>();
        for (String name : FIXTURES) {
            for (ReferenceFixtures.Case c : ReferenceFixtures.load(name)) {
                for (double dt : new double[] {Double.MIN_VALUE, -Double.MIN_VALUE, 1e-300,
                        -1e-300}) {
                    checkUnmoved(c.id() + " dt=" + dt, c.initial(), c.mu(), dt, failures);
                }
            }
        }
        checkUnmoved("fuzz", state(-94238.89448447604, -2.7786873799902983E7,
                -2.6313547003784644E11, 6.036237846606442E-12, -5.539849304016658E-19,
                3.732705599891065E-15), 1.0, Double.MIN_VALUE, failures);
        assertTrue(failures.isEmpty(), failures.size() + " failures, first: "
                + (failures.isEmpty() ? "" : failures.get(0)));
    }

    private void checkUnmoved(String id, StateVector s, double mu, double dt,
            List<String> failures) {
        PropagationResult result = propagator.propagate(s, mu, dt);
        if (!(result instanceof PropagationResult.Success ok)) {
            failures.add(id + ": " + result);
            return;
        }
        double dr = ok.state().position().minus(s.position()).norm() / s.position().norm();
        double dv = ok.state().velocity().minus(s.velocity()).norm() / s.velocity().norm();
        if (!(dr <= 1e-14 && dv <= 1e-14)
                || Double.doubleToRawLongBits(ok.elapsedTime())
                        != Double.doubleToRawLongBits(dt)) {
            failures.add(id + ": moved by " + dr + ", " + dv);
        }
    }

    /** D3: velocity on near-radial hyperbolic spans that end just before periapsis. */
    @Test
    void nearRadialSpansEndingJustBeforePeriapsisMeetTheVelocityTarget() {
        // {r0, v0, mu, dt, expected v, limit}
        double[][] cases = {
                {33565785.78737957, 241611.6441605562, -25244398.35466779, -176905.43706630138,
                        -1270.9163670717437, 133052.79811902664, 398600441800000.0,
                        189.46996854392694, -1339635.677729174503, -223440.3404551213517,
                        620621.4487460947182, 6.882e-4},
                {124937148501.4859, 7121107151.025187, -82704284999.39574, -3077361047.2850146,
                        -175401936.25416318, 2037111845.1040304, 1.32712440018e+20,
                        40.59875375837505, -3077560374.700949622, -175413298.1660830344,
                        2037243791.953570645, 3.818e-4},
                {26915126.793971855, 23549188.33249218, 22022980.691660073, -5922607.894647886,
                        -5181934.12744973, -4846090.009215582, 398600441800000.0,
                        4.544466738210179, -6155759.145272933, -5594368.275384351,
                        -5414069.868380513, 7.735e-4},
                {26915126.79400365, 23549188.332487132, 22022980.691626612, -5922610.855947473,
                        -5181936.718412979, -4846092.432257019, 398600441800000.0,
                        4.54446446598705, -6155762.253664424, -5594370.846854823,
                        -5414072.143584183, 7.735e-4},
                {138172954396.64297, 58380046322.01604, -69747705.94362241, -19374389.60592545,
                        -8185933.113043045, 9821.82103243955, 1.32712440018e+20,
                        7131.5651740707235, -31925964.57907596, -17207997.28117712,
                        -6713699.429331419, 1.601e-2},
                {138172954396.6429, 58380046322.01618, -69747705.94332379, -19374389.59624798,
                        -8185933.1089541875, 9821.82102753357, 1.32712440018e+20,
                        7131.565177632778, -31925964.56752159, -17207997.27876747,
                        -6713699.433685907, 1.601e-2},
        };
        for (double[] c : cases) {
            StateVector s = state(c[0], c[1], c[2], c[3], c[4], c[5]);
            PropagationResult.Success ok = success(propagator.propagate(s, c[6], c[7]));
            double error = ok.state().velocity().minus(new Vector3(c[8], c[9], c[10])).norm();
            assertTrue(error <= c[11], "velocity error " + error + " > " + c[11]);
        }
    }

    /** D4: |h| subnormal. Checked against direct numerical integration. */
    @Test
    void subnormalAngularMomentumPropagates() {
        checkAgainstIntegration(state(3000000.0, 4000000.0, 0.0, -0.003, -0.004, 4.9E-324),
                398600441800000.0, 10.0);
        checkAgainstIntegration(state(4.9E-324, -3.6244575489524037E8, 4.9E-324, 1.0E-300,
                -4.9E-324, -0.0), 6.952445403849513E15, -0.07576745735746047);
        checkAgainstIntegration(state(3000000.0, 4000000.0, 0.0, -0.003, -0.004, 4.9E-324),
                398600441800000.0, -10.0);
    }

    private void checkAgainstIntegration(StateVector s, double mu, double dt) {
        PropagationResult.Success ok = success(propagator.propagate(s, mu, dt));
        // 1000 steps: truncation is negligible over these spans, and more steps only add rounding.
        StateVector expected = Rk4Fall.integrate(s, mu, dt, 1000);
        assertTrue(ok.state().position().minus(expected.position()).norm() <= 1e-5, ok::toString);
        assertTrue(ok.state().velocity().minus(expected.velocity()).norm() <= 1e-7, ok::toString);
    }

    /** D5: a finite input too large for the classification fails; it does not throw. */
    @Test
    void enormousInputFailsWithoutThrowing() {
        PropagationResult result = propagator.propagate(
                state(1.7976931348623157E308, 7.437404649863683E11, 6.259544100486093E-12, -1.0,
                        1.0E-300, 2.938652206416886E-26),
                1.7976931348623157E308, 4.9E-324);
        PropagationResult.Failure failure =
                assertInstanceOf(PropagationResult.Failure.class, result);
        assertEquals(FailureReason.NUMERICAL_FAILURE, failure.reason());
        assertNull(failure.diagnostics().finalInvariants());
    }

    /** D4, broadly: in-range states parallel to within rounding never fail numerically. */
    @Test
    void nearlyRadialInRangeStatesDoNotFailNumerically() {
        SplittableRandom random = new SplittableRandom(20261214L);
        double[] tiny = {Double.MIN_VALUE, -Double.MIN_VALUE, 1e-310, 1e-300, -1e-200, 1e-170};
        for (int i = 0; i < 2_000; i++) {
            double radius = Math.pow(10.0, 2.0 + 10.0 * random.nextDouble());
            double speed = Math.pow(10.0, -3.0 + 6.0 * random.nextDouble());
            double sign = random.nextBoolean() ? 1.0 : -1.0;
            // r along x, v along x but for one component far below rounding.
            StateVector s = state(radius, 0.0, 0.0, sign * speed,
                    tiny[random.nextInt(tiny.length)], 0.0);
            double dt = (random.nextBoolean() ? 1.0 : -1.0) * 1e-3 * radius / speed;
            PropagationResult result = propagator.propagate(s, 398600441800000.0, dt);
            if (result instanceof PropagationResult.Failure failure) {
                assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, failure.reason(),
                        () -> s + " dt=" + dt + ": " + failure.message());
            }
        }
    }

    /**
     * D5, broadly: unusual finite values never make the engine throw. Magnitudes stay within
     * 1e±12, because inputs far outside the supported range can occupy the near-radial
     * classification for seconds.
     */
    @Test
    void unusualFiniteInputsNeverThrow() {
        SplittableRandom random = new SplittableRandom(20261214L);
        double[] special = {0.0, -0.0, Double.MIN_VALUE, 1.0, 1e-300};
        for (int i = 0; i < 5_000; i++) {
            double[] x = new double[8];
            for (int j = 0; j < x.length; j++) {
                x[j] = random.nextInt(4) == 0 ? special[random.nextInt(special.length)]
                        : (random.nextDouble() - 0.5) * Math.pow(10.0, random.nextInt(25) - 12);
            }
            StateVector s = state(x[0], x[1], x[2], x[3], x[4], x[5]);
            try {
                propagator.propagate(s, Math.abs(x[6]), x[7]);
            } catch (RuntimeException e) {
                throw new AssertionError("threw for " + s + " mu=" + Math.abs(x[6]) + " dt="
                        + x[7], e);
            }
        }
    }
}
