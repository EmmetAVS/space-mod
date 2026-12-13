package spacemod.orbit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Chains 1/20 s steps for 30 days (51,840,000 calls) on the circular, elliptic and hyperbolic
 * task cases and reports the distance to a single call. Report only. Tag: slow.
 */
@Tag("slow")
class ChainedStepSlowTest {

    @Test
    void reportThirtyDaysOfChainedSteps() {
        double mu = 3.986004418e14;
        Vector3 r0 = new Vector3(7_000_000.0, 0, 0);
        double[] speeds = {7546.053290107542, 9241.990066306838, 11931.35787087359};
        String[] names = {"circular", "elliptic", "hyperbolic"};
        KeplerPropagator p = new KeplerPropagator();
        long[] checkpoints = {1_728_000L, 12_096_000L, 51_840_000L};
        String[] labels = {"1 day", "7 days", "30 days"};
        for (int i = 0; i < 3; i++) {
            StateVector start = new StateVector(r0, new Vector3(0, speeds[i], 0));
            StateVector s = start;
            long done = 0;
            for (int k = 0; k < checkpoints.length; k++) {
                for (; done < checkpoints[k]; done++) {
                    s = ((PropagationResult.Success) p.propagate(s, mu, ChainedStepTest.STEP))
                            .state();
                }
                StateVector single = ((PropagationResult.Success) p.propagate(start, mu,
                        checkpoints[k] * ChainedStepTest.STEP)).state();
                System.out.printf("chained %-10s %-8s steps=%-9d |chained - single| = %.3e m, "
                                + "%.3e m/s%n", names[i], labels[k], done,
                        s.position().minus(single.position()).norm(),
                        s.velocity().minus(single.velocity()).norm());
            }
        }
    }
}
