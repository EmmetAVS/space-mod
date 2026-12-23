package spacemod.orbit;

import java.util.Map;
import java.util.TreeMap;

/**
 * Errors against the committed development fixtures, and the largest ratio of each success check,
 * for whichever KeplerPropagator is first on the class path. See run.sh.
 */
public final class Thresholds {
    public static void main(String[] args) {
        KeplerPropagator.recordChecks = true;
        KeplerPropagator k = new KeplerPropagator();
        double[] checks = new double[5];
        for (String file : new String[] {"envelope.csv", "near_radial_flyby.csv", "near_radial.csv", "spec_cases.csv",
                "near_one.csv", "near_parabolic_long.csv", "long.csv"}) {
            int cases = 0;
            int over = 0;
            double worst = 0;
            Map<String, Integer> failures = new TreeMap<>();
            for (ReferenceFixtures.Case c : ReferenceFixtures.load(file)) {
                cases++;
                PropagationResult r = k.propagate(c.initial(), c.mu(), c.dt());
                if (!(r instanceof PropagationResult.Success s)) {
                    failures.merge(((PropagationResult.Failure) r).reason().toString(), 1, Integer::sum);
                    continue;
                }
                double[] ratios = KeplerPropagator.LAST_CHECKS.get();
                for (int i = 0; ratios != null && i < checks.length; i++) {
                    checks[i] = Math.max(checks[i], ratios[i]);
                }
                if (Double.isNaN(c.expected().position().x())) {
                    continue;
                }
                AccuracyLimits limits = c.limits();
                AccuracyLimits.Errors e = AccuracyLimits.errors(c.initial(), s.state(), c.expected(), c.mu());
                double ratio = Math.max(e.position() / limits.position(), e.velocity() / limits.velocity());
                worst = Math.max(worst, ratio);
                over += ratio > 1 ? 1 : 0;
            }
            System.out.printf("%-26s %5d cases, worst error/limit %.3f, over limit %d, failures %s%n",
                    file, cases, worst, over, failures);
        }
        System.out.printf("largest check ratios (1 fails): energy %.2e, momentum %.2e, radius %.2e, "
                + "radial velocity %.2e, Kepler residual %.2e%n", checks[0], checks[1], checks[2], checks[3], checks[4]);
    }
}
