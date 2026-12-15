package spacemod.orbit;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Accuracy achieved on exactly the benchmark workloads ({@code referenceMix} = spec_cases.csv,
 * {@code envelope} = envelope.csv): maximum and median position and velocity errors, drifts, and
 * mean iterations. Report only. Tag: slow.
 */
@Tag("slow")
class AccuracyReport {

    @Test
    void reportAccuracyOnBenchmarkWorkloads() {
        for (String file : List.of("spec_cases.csv", "envelope.csv")) {
            List<ReferenceFixtures.Case> cases = ReferenceFixtures.load(file);
            KeplerPropagator p = new KeplerPropagator();
            double[] pos = new double[cases.size()];
            double[] vel = new double[cases.size()];
            double[] energy = new double[cases.size()];
            double[] h = new double[cases.size()];
            long iterations = 0;
            for (int i = 0; i < cases.size(); i++) {
                ReferenceFixtures.Case c = cases.get(i);
                PropagationResult.Success ok =
                        (PropagationResult.Success) p.propagate(c.initial(), c.mu(), c.dt());
                AccuracyLimits.Errors e =
                        AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
                pos[i] = e.position();
                vel[i] = e.velocity();
                energy[i] = e.energyDrift();
                h[i] = e.angularMomentumDrift();
                iterations += ok.diagnostics().iterations();
            }
            System.out.printf("%s (%d cases): position max %.3e median %.3e m; velocity max %.3e "
                            + "median %.3e m/s; energy drift max %.3e; h drift max %.3e "
                            + "median %.3e; mean iterations %.2f%n", file, cases.size(),
                    max(pos), median(pos), max(vel), median(vel), max(energy), max(h), median(h),
                    (double) iterations / cases.size());
        }
    }

    private static double max(double[] a) {
        return Arrays.stream(a).max().orElse(Double.NaN);
    }

    private static double median(double[] a) {
        double[] s = a.clone();
        Arrays.sort(s);
        return s[s.length / 2];
    }
}
