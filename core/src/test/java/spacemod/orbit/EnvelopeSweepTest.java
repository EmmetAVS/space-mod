package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Every row of the 2000-case envelope fixture (D8: μ 1e-2…2e20 m³/s², |r₀| 10 m…1.5e13 m,
 * e 0…10 with 20% within 1e-3 of 1, |Δt| 1 s…30 days, random orientation and sign) must meet
 * the D7 limits with the D16 conditioning allowance, and the D6/D15 drift limits. Prints the
 * worst errors per conic class, in metres and in ulps of R.
 */
class EnvelopeSweepTest {

    @Test
    void everyEnvelopeCaseMeetsLimits() {
        KeplerPropagator propagator = new KeplerPropagator();
        List<String> violations = new ArrayList<>();
        Map<String, double[]> worst = new TreeMap<>();
        for (ReferenceFixtures.Case c : ReferenceFixtures.load("envelope.csv")) {
            PropagationResult result = propagator.propagate(c.initial(), c.mu(), c.dt());
            if (!(result instanceof PropagationResult.Success ok)) {
                violations.add(c.id() + ": " + result);
                continue;
            }
            AccuracyLimits limits = c.limits();
            AccuracyLimits.Errors e =
                    AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
            String v = limits.violation(e);
            if (v != null) {
                violations.add(c.id() + " (" + c.note() + ", N="
                        + Math.abs(c.dt()) / c.period() + "): " + v);
            }
            double bigR = Math.max(c.initial().position().norm(), c.expected().position().norm());
            double[] w = worst.computeIfAbsent(c.conic(), k -> new double[8]);
            w[0] = Math.max(w[0], e.position());
            w[1] = Math.max(w[1], e.position() / Math.ulp(bigR));
            w[2] = Math.max(w[2], e.velocity());
            w[3] = Math.max(w[3], e.energyDrift());
            w[4] = Math.max(w[4], e.angularMomentumDrift());
            w[5] = Math.max(w[5], ok.diagnostics().iterations());
            w[6] = Math.max(w[6], Math.max(e.position() / limits.position(),
                    e.velocity() / limits.velocity()));
            w[7] = Math.max(w[7], Math.max(e.energyDrift() / limits.energyDrift(),
                    e.angularMomentumDrift() / limits.angularMomentumDrift()));
        }
        worst.forEach((conic, w) -> System.out.printf(
                "envelope %-10s worst: position %.3e m (%.1f ulp of R), velocity %.3e m/s, "
                        + "energy drift %.3e, h drift %.3e, max iterations %.0f; "
                        + "worst fraction of limit used: state %.2f, drifts %.2f%n",
                conic, w[0], w[1], w[2], w[3], w[4], w[5], w[6], w[7]));
        violations.forEach(System.out::println);
        assertTrue(violations.isEmpty(), violations.size() + " violations, first: "
                + (violations.isEmpty() ? "" : violations.get(0)));
    }
}
