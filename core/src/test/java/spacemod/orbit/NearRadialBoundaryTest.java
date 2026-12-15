package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The near-radial rule at its boundary (D9), using near_radial.csv: inbound states at
 * |r₀| = 7e6 m with periapsis 1.01e-6, 0.99e-6 and 1e-3 of |r₀|, and spans ending before, at and
 * after periapsis. The generator marks the spans that reach below 1e-6·|r₀|.
 *
 * <p>The 1.01e-6 "at periapsis" row is the one where D6 matters: it prints the energy drift
 * under the task's original normalisation μ/|r₀| next to D6's μ/min(|r₀|, |r_f|).
 */
class NearRadialBoundaryTest {

    static java.util.List<ReferenceFixtures.Case> cases() {
        return ReferenceFixtures.load("near_radial.csv");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void succeedsOrFailsAtTheBoundary(ReferenceFixtures.Case c) {
        boolean expectFailure = Boolean.parseBoolean(c.extra().get(0));
        PropagationResult result = new KeplerPropagator().propagate(c.initial(), c.mu(), c.dt());
        if (expectFailure) {
            PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                    result, () -> c.id() + " should fail: " + result);
            assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, f.reason());
            return;
        }
        PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class, result,
                () -> c.id() + " should succeed: " + result);
        AccuracyLimits limits = c.limits();
        AccuracyLimits.Errors e =
                AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
        assertNull(limits.violation(e), () -> c.id() + ": " + limits.violation(e));
        assertTrue(ok.diagnostics().energyDrift() <= AccuracyLimits.ENERGY_DRIFT);
        assertTrue(ok.diagnostics().minimumDistanceInSpan()
                >= 1e-6 * c.initial().position().norm());
        double e0 = Invariants.of(c.initial(), c.mu()).specificEnergy();
        double e1 = Invariants.of(ok.state(), c.mu()).specificEnergy();
        System.out.printf("%s: energy drift D6 %.3e, task normalisation mu/|r0| %.3e, "
                        + "position error %.3e m, velocity error %.3e m/s%n", c.id(),
                ok.diagnostics().energyDrift(),
                Math.abs(e1 - e0) * c.initial().position().norm() / c.mu(), e.position(),
                e.velocity());
    }
}
