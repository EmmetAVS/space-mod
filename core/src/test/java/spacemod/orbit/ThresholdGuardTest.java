package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * CORE-13 R4: spans that lose the most precision when a threshold of the propagator is degraded,
 * against 80-digit references. The table of thresholds in {@code docs/orbit-engine.md} says which
 * change each group detects.
 *
 * <p>The group {@code restarted root} guards no number but a step: the sub-ulp correction of χ when
 * a restarted leg's bracket closes. Without it those flybys reach 0.96 of the limit.
 *
 * <p>Most degradations stay inside the accuracy limits, so the tolerance here is tighter: 32
 * roundings (2⁻⁵³) of the final distance or speed beyond the conditioning allowance 8κ. The
 * propagator loses at most about 5; every degradation loses more than 70.
 */
class ThresholdGuardTest {
    private static final double ROUNDINGS = 32;
    private static final double U = 0x1p-53;

    @Test
    void everyThresholdKeepsItsPrecision() {
        List<ReferenceFixtures.Case> cases = ReferenceFixtures.load("threshold_guards.csv");
        Map<String, Double> worst = new TreeMap<>();
        List<String> failures = new ArrayList<>();
        for (ReferenceFixtures.Case c : cases) {
            PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class,
                    new KeplerPropagator().propagate(c.initial(), c.mu(), c.dt()), c.id());
            assertTrue(ok.diagnostics().accuracyGuaranteed(), c.id());
            AccuracyLimits limits = c.limits();
            Vector3 r = c.expected().position();
            Vector3 v = c.expected().velocity();
            double position = excess(ok.state().position(), r, c.kappaPos(), limits.position());
            double velocity = excess(ok.state().velocity(), v, c.kappaVel(), limits.velocity());
            double used = Math.max(position, velocity);
            worst.merge(c.note(), used, Math::max);
            if (!(used <= 1)) {
                failures.add(c.id() + " uses " + used + " of its tolerance");
            }
        }
        System.out.println("threshold guards, worst share of the tolerance: " + worst);
        assertEquals(8, worst.size());
        assertTrue(failures.isEmpty(), failures.toString());
    }

    /** The error as a share of 32 roundings plus 8κ, or of the accuracy limit if that is less. */
    private static double excess(Vector3 actual, Vector3 expected, double kappa, double limit) {
        double tolerance = ROUNDINGS * U * expected.norm()
                + AccuracyLimits.KAPPA_FACTOR * kappa;
        return actual.minus(expected).norm() / Math.min(tolerance, limit);
    }
}
