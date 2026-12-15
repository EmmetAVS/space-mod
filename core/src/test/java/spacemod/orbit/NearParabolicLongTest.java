package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Long near-parabolic spans (ExecPlan Milestone 10, D34): |e − 1| from 1e-12 to 1e-3, starting at
 * 10 m to 1e4 m with μ up to 2e20, so the orbit grows by up to 1e9 over 1 h to 30 days. Every row
 * of {@code near_parabolic_long.csv} (80-digit reference with κ) must meet the task spec's
 * accuracy targets and report {@code accuracyGuaranteed}. Before D34 such spans drifted in
 * angular momentum by up to 327 times the limit.
 */
class NearParabolicLongTest {

    @Test
    void everySpanMeetsTheSpecTargets() {
        KeplerPropagator propagator = new KeplerPropagator();
        List<ReferenceFixtures.Case> cases = ReferenceFixtures.load("near_parabolic_long.csv");
        assertEquals(120, cases.size());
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
            String group = c.dt() > 0 ? "forward" : "backward";
            double[] w = worst.computeIfAbsent(group, k -> new double[2]);
            w[0] = Math.max(w[0], Math.max(e.position() / limits.position(),
                    e.velocity() / limits.velocity()));
            w[1] = Math.max(w[1], Math.max(e.energyDrift() / limits.energyDrift(),
                    e.angularMomentumDrift() / limits.angularMomentumDrift()));
        }
        worst.forEach((g, w) -> System.out.printf(
                "near-parabolic long %-8s worst fraction of limit used: state %.3f, drifts %.3f%n",
                g, w[0], w[1]));
        violations.forEach(System.out::println);
        assertTrue(violations.isEmpty(), violations.size() + " violations, first: "
                + (violations.isEmpty() ? "" : violations.get(0)));
    }
}
