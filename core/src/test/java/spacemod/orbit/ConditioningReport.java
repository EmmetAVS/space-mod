package spacemod.orbit;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * D33 report: for every fixture, the error against the reference, the algorithmic budget (the
 * limit without the conditioning allowance) and the conditioning allowance 8κ, listed
 * separately. A pass that needs more than half of 8κ on top of the algorithmic budget is flagged,
 * because it depends mostly on the problem's conditioning rather than on the engine. Report only;
 * the limits themselves are enforced by the fixture tests. Tag: slow.
 */
@Tag("slow")
class ConditioningReport {

    private static final List<String> FIXTURES = List.of("spec_cases.csv", "rotated_cases.csv",
            "near_one.csv", "long.csv", "envelope.csv", "near_radial.csv",
            "near_radial_flyby.csv", "near_parabolic_long.csv", "chained.csv");

    @Test
    void reportErrorBudgetAndConditioningSeparately() {
        KeplerPropagator p = new KeplerPropagator();
        for (String file : FIXTURES) {
            int n = 0;
            int usesKappa = 0;
            int flagged = 0;
            double worstAlgorithmic = 0.0;
            String worstCase = "";
            for (ReferenceFixtures.Case c : ReferenceFixtures.load(file)) {
                if (!(p.propagate(c.initial(), c.mu(), c.dt())
                        instanceof PropagationResult.Success ok)) {
                    continue;
                }
                n++;
                AccuracyLimits.Errors e =
                        AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
                AccuracyLimits budget = AccuracyLimits.of(c.initial(), c.expected(), c.mu(),
                        c.dt(), c.period());
                double[][] parts = {
                    {e.position(), budget.position(), 8.0 * c.kappaPos()},
                    {e.velocity(), budget.velocity(), 8.0 * c.kappaVel()}};
                boolean uses = false;
                boolean flag = false;
                for (double[] part : parts) {
                    double error = part[0];
                    double algorithmic = part[1];
                    double kappa = part[2];
                    if (error > algorithmic) {
                        uses = true;
                        if (error > algorithmic + 0.5 * kappa) {
                            flag = true;
                            System.out.printf("  %s %s: error %.3e > algorithmic budget %.3e "
                                    + "+ half of 8κ (8κ = %.3e)%n", file, c.id(), error,
                                    algorithmic, kappa);
                        }
                    }
                    double used = error / algorithmic;
                    if (used > worstAlgorithmic) {
                        worstAlgorithmic = used;
                        worstCase = c.id();
                    }
                }
                usesKappa += uses ? 1 : 0;
                flagged += flag ? 1 : 0;
            }
            System.out.printf("%s: %d successes; %d need part of 8κ beyond the algorithmic "
                    + "budget, %d need more than half of it; worst error / algorithmic budget "
                    + "%.3g (%s)%n", file, n, usesKappa, flagged, worstAlgorithmic, worstCase);
        }
    }
}
