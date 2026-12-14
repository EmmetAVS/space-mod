package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Contract corrections from the approved requirements decisions (ExecPlan Milestone 7): settings
 * guarantees (P6), the failure taxonomy for finite inputs (P5), exact radial detection (P4) and
 * {@link Diagnostics#accuracyGuaranteed()}.
 */
class ContractTest {

    private static final double MU = 3.986004418e14;
    private static final StateVector CIRCULAR = new StateVector(new Vector3(7e6, 0, 0),
            new Vector3(0, 7546.053290107542, 0));

    private static PropagationResult run(StateVector s, double mu, double dt) {
        return new KeplerPropagator().propagate(s, mu, dt);
    }

    private static StateVector state(double rx, double ry, double rz, double vx, double vy,
            double vz) {
        return new StateVector(new Vector3(rx, ry, rz), new Vector3(vx, vy, vz));
    }

    // --- P6: settings ---

    @ParameterizedTest
    @ValueSource(doubles = {0.0, 1e-7, 9.999999999999998e-7, -1e-6})
    void rejectsMinimumDistanceFractionBelowFloor(double f) {
        assertThrows(IllegalArgumentException.class, () -> new SolverSettings(64, 0x1p-51, f));
    }

    @Test
    void acceptsMinimumDistanceFractionAtFloor() {
        assertThrows(IllegalArgumentException.class,
                () -> new SolverSettings(64, 0x1p-51, Math.nextDown(1e-6)));
        assertEquals(1e-6, new SolverSettings(64, 0x1p-51, 1e-6).minimumDistanceFraction());
        assertEquals(SolverSettings.MIN_DISTANCE_FRACTION_FLOOR,
                SolverSettings.DEFAULT.minimumDistanceFraction());
    }

    @Test
    void looseToleranceIsDiagnosticMode() {
        KeplerPropagator loose = new KeplerPropagator(new SolverSettings(64, 1e-8, 1e-6));
        PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class,
                loose.propagate(CIRCULAR, MU, 1000));
        assertFalse(ok.diagnostics().accuracyGuaranteed());
        KeplerPropagator tight = new KeplerPropagator(new SolverSettings(64, 0x1p-60, 1e-6));
        assertTrue(tight.propagate(CIRCULAR, MU, 1000).diagnostics().accuracyGuaranteed());
    }

    // --- accuracyGuaranteed and the supported range ---

    @Test
    void guaranteedInsideRange() {
        assertTrue(run(CIRCULAR, MU, 1000).diagnostics().accuracyGuaranteed());
        assertTrue(run(CIRCULAR, MU, 0).diagnostics().accuracyGuaranteed());
        assertTrue(run(CIRCULAR, MU, -30 * 86400).diagnostics().accuracyGuaranteed());
    }

    @Test
    void notGuaranteedOutsideRange() {
        assertFalse(run(CIRCULAR, MU, 30 * 86400 + 1).diagnostics().accuracyGuaranteed());
        assertFalse(run(CIRCULAR, 2.1e20, 1).diagnostics().accuracyGuaranteed());
        assertFalse(run(CIRCULAR, 9e-3, 1).diagnostics().accuracyGuaranteed());
        assertFalse(run(state(9.99, 0, 0, 0, 1e-3, 0), 1, 1).diagnostics()
                .accuracyGuaranteed());
        assertFalse(run(state(1.6e13, 0, 0, 0, 1, 0), MU, 1).diagnostics()
                .accuracyGuaranteed());
        // e ≈ 12: far beyond escape speed at periapsis.
        double vp = Math.sqrt(MU * 13 / 7e6);
        assertFalse(run(state(7e6, 0, 0, 0, vp, 0), MU, 60).diagnostics().accuracyGuaranteed());
    }

    @Test
    void failuresAreNeverGuaranteed() {
        assertFalse(run(state(7e6, 0, 0, 1, 0, 0), MU, 60).diagnostics().accuracyGuaranteed());
        assertFalse(run(CIRCULAR, -1, 60).diagnostics().accuracyGuaranteed());
    }

    // --- P5: finite inputs are never INVALID_INPUT because of their magnitude ---

    @ParameterizedTest
    @ValueSource(strings = {"1e200,1e200,0,0,1,0", "7e6,0,0,0,1e300,0", "1e308,1e308,0,0,1,1",
        "1e-300,0,0,0,1e-300,0"})
    void unrepresentableQuantitiesAreNumericalFailures(String spec) {
        String[] p = spec.split(",");
        StateVector s = state(Double.parseDouble(p[0]), Double.parseDouble(p[1]),
                Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]),
                Double.parseDouble(p[5]));
        PropagationResult r = run(s, MU, 60);
        if (r instanceof PropagationResult.Failure f) {
            assertEquals(FailureReason.NUMERICAL_FAILURE, f.reason(), f.message());
            assertTrue(f.message().contains("not representable"), f.message());
            assertNotNull(f.diagnostics().conic());
        } else {
            PropagationResult.Success ok = (PropagationResult.Success) r;
            assertTrue(ok.state().position().isFinite() && ok.state().velocity().isFinite());
            assertFalse(ok.diagnostics().accuracyGuaranteed());
        }
    }

    @Test
    void outOfRangeButRepresentableSucceeds() {
        // |r₀| = 1 m and μ = 1e-6: outside the range, propagated on a best-effort basis.
        PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class,
                run(state(1, 0, 0, 0, 1e-3, 0), 1e-6, 10));
        assertFalse(ok.diagnostics().accuracyGuaranteed());
    }

    // --- P4: radial means exactly zero angular momentum ---

    @Test
    void subnormalRadialIsDetectedExactly() {
        PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                run(state(1e-200, 3e-200, 0, 2e-200, 6e-200, 0), 1, 1));
        assertEquals(FailureReason.UNSUPPORTED_RADIAL, f.reason());
    }

    @Test
    void underflowingCrossProductIsNotRadial() {
        // x·vy − y·vx = (nextUp(1e-155) − 1e-155)·1e-155 ≈ 1.7e-326 ≠ 0 exactly, which is below
        // half the smallest subnormal, so the double cross product rounds it to zero.
        Vector3 r = new Vector3(Math.nextUp(1e-155), 1e-155, 0);
        Vector3 v = new Vector3(1e-155, 1e-155, 0);
        assertEquals(0.0, r.cross(v).z(), "the double cross product underflows");
        assertFalse(KeplerPropagator.isExactlyRadial(r, v));
        PropagationResult res = run(new StateVector(r, v), 1, 1);
        if (res instanceof PropagationResult.Failure f) {
            assertNotEquals(FailureReason.UNSUPPORTED_RADIAL, f.reason());
        }
    }

    @Test
    void parallelOnlyWithinRoundingIsNotRadial() {
        // v = 0.1·r rounded: parallel to within rounding, not exactly.
        Vector3 r = new Vector3(7e6, 3e6, 1e6);
        Vector3 v = new Vector3(0.1 * 7e6, 0.1 * 3e6, 0.1 * 1e6 * (1 + 0x1p-52));
        assertFalse(KeplerPropagator.isExactlyRadial(r, v));
        Vector3 exact = new Vector3(2 * 7e6, 2 * 3e6, 2 * 1e6);
        assertTrue(KeplerPropagator.isExactlyRadial(r, exact));
    }

    @Test
    void radialTakesPrecedenceOverUnrepresentableQuantities() {
        PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                run(state(1e300, 0, 0, 1e300, 0, 0), 1, 60));
        assertEquals(FailureReason.UNSUPPORTED_RADIAL, f.reason());
    }
}
