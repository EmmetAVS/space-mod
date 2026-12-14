package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * The D32 success checks (decision P7; ExecPlan Milestone 10). A corrupted result must be
 * reported as {@code NUMERICAL_FAILURE}, and no fixture may come near a check: every ratio stays
 * at least 16 times below its threshold, so the checks never reject a correct result.
 */
@Isolated
class SuccessChecksTest {

    private static final String[] FIXTURES = {"spec_cases.csv", "rotated_cases.csv",
        "near_one.csv", "long.csv", "envelope.csv", "near_radial.csv", "near_radial_flyby.csv",
        "chained.csv"};

    @AfterEach
    void reset() {
        KeplerPropagator.faultInjection = 0.0;
        KeplerPropagator.recordChecks = false;
        KeplerPropagator.LAST_CHECKS.remove();
    }

    @Test
    void corruptedResultIsANumericalFailure() {
        ReferenceFixtures.Case c = ReferenceFixtures.load("spec_cases.csv").get(0);
        KeplerPropagator.faultInjection = 1e-9;
        PropagationResult r = new KeplerPropagator().propagate(c.initial(), c.mu(), c.dt());
        PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class, r);
        assertEquals(FailureReason.NUMERICAL_FAILURE, f.reason());
        assertTrue(f.message().startsWith("result failed the "), f.message());
    }

    @Test
    void uncorruptedResultSucceeds() {
        ReferenceFixtures.Case c = ReferenceFixtures.load("spec_cases.csv").get(0);
        assertInstanceOf(PropagationResult.Success.class,
                new KeplerPropagator().propagate(c.initial(), c.mu(), c.dt()));
    }

    @Test
    void everyFixtureStaysWellInsideTheChecks() {
        KeplerPropagator.recordChecks = true;
        List<String> close = new ArrayList<>();
        String[] names = {"energy", "angular momentum", "radius", "radial velocity", "Kepler"};
        double[] worst = new double[5];
        for (String fixture : FIXTURES) {
            for (ReferenceFixtures.Case c : ReferenceFixtures.load(fixture)) {
                KeplerPropagator.LAST_CHECKS.remove();
                PropagationResult r = new KeplerPropagator().propagate(c.initial(), c.mu(), c.dt());
                double[] ratios = KeplerPropagator.LAST_CHECKS.get();
                if (!(r instanceof PropagationResult.Success) || ratios == null) {
                    continue; // expected failures are covered by their own tests
                }
                for (int i = 0; i < ratios.length; i++) {
                    worst[i] = Math.max(worst[i], ratios[i]);
                    if (!(ratios[i] <= 1.0 / 16.0)) {
                        close.add(fixture + " " + c.id() + ": " + names[i] + " ratio " + ratios[i]);
                    }
                }
            }
        }
        for (int i = 0; i < names.length; i++) {
            System.out.printf("success check %-16s worst ratio %.3g%n", names[i], worst[i]);
        }
        assertTrue(close.isEmpty(), close.size() + " cases within 16x of a check: " + close);
    }
}
