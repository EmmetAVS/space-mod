package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Near-radial spans that must succeed (audit finding C3; ExecPlan Milestone 9, D31): hyperbolas,
 * near-parabolic orbits and ellipses whose periapsis lies between 1.0001e-6 and 1e-2 of |r₀|,
 * ending before, just after or well past periapsis, in both directions. Every row of
 * {@code near_radial_flyby.csv} (80-digit reference with κ) must meet the task spec's accuracy
 * targets, and must report {@code accuracyGuaranteed}.
 */
class NearRadialFlybyTest {

    @Test
    void everyFlybyMeetsTheSpecTargets() {
        KeplerPropagator propagator = new KeplerPropagator();
        List<ReferenceFixtures.Case> cases = ReferenceFixtures.load("near_radial_flyby.csv");
        assertEquals(360, cases.size());
        List<String> violations = new ArrayList<>();
        Map<String, double[]> worst = new TreeMap<>();
        for (ReferenceFixtures.Case c : cases) {
            PropagationResult result = propagator.propagate(c.initial(), c.mu(), c.dt());
            if (!(result instanceof PropagationResult.Success ok)) {
                violations.add(c.id() + ": " + result);
                continue;
            }
            if (!ok.diagnostics().accuracyGuaranteed()) {
                violations.add(c.id() + ": accuracyGuaranteed is false");
            }
            AccuracyLimits limits = c.limits();
            AccuracyLimits.Errors e =
                    AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
            String v = limits.violation(e);
            if (v != null) {
                violations.add(c.id() + " (" + c.note() + "): " + v);
            }
            String group = c.id().split("_")[1];
            double[] w = worst.computeIfAbsent(group, k -> new double[2]);
            w[0] = Math.max(w[0], Math.max(e.position() / limits.position(),
                    e.velocity() / limits.velocity()));
            w[1] = Math.max(w[1], Math.max(e.energyDrift() / limits.energyDrift(),
                    e.angularMomentumDrift() / limits.angularMomentumDrift()));
        }
        worst.forEach((g, w) -> System.out.printf(
                "near-radial flyby %-6s worst fraction of limit used: state %.3f, drifts %.3f%n",
                g, w[0], w[1]));
        violations.forEach(System.out::println);
        assertTrue(violations.isEmpty(), violations.size() + " violations, first: "
                + (violations.isEmpty() ? "" : violations.get(0)));
    }
}
