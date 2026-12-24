package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * CORE-13 R1: the near-radial rule for minimum-distance fractions up to the largest double below
 * 1, against the 80-digit answers of {@code tools/reference/near_radial_fraction.py}, and quickly.
 */
class NearRadialFractionTest {
    /** R1: one call takes at most half a second once the JVM is warm. */
    private static final double SLOWEST_MS = 500;

    private static PropagationResult propagate(NearRadialClassifierTest.Row row) {
        return new KeplerPropagator(new SolverSettings(64, 0x1p-51, row.f()))
                .propagate(new StateVector(row.r(), row.v()), row.mu(), row.dt());
    }

    @Test
    void everyFractionIsDecidedCorrectlyAndQuickly() {
        List<NearRadialClassifierTest.Row> rows =
                NearRadialClassifierTest.rows("near_radial_fraction.csv");
        assertEquals(1000, rows.size());
        for (NearRadialClassifierTest.Row row : rows.subList(0, 200)) {
            propagate(row);
        }
        List<String> wrong = new ArrayList<>();
        double slowest = 0;
        for (NearRadialClassifierTest.Row row : rows) {
            long start = System.nanoTime();
            PropagationResult result = propagate(row);
            slowest = Math.max(slowest, (System.nanoTime() - start) / 1e6);
            boolean asExpected = row.inside()
                    ? result instanceof PropagationResult.Failure f
                            && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE
                    : result instanceof PropagationResult.Success;
            if (!asExpected) {
                wrong.add(row.id() + " expected inside=" + row.inside() + " got " + result);
            }
        }
        System.out.printf("near-radial fractions: slowest call %.1f ms%n", slowest);
        assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + wrong);
        assertTrue(slowest <= SLOWEST_MS, "slowest call " + slowest + " ms");
    }

    @Test
    void theSpecCasesFail() {
        refused(0.99999, 3.98600435507e14, new Vector3(20000000, 0, 0),
                new Vector3(0, 3156.7, 0), 7600);
        refused(0.9999999999997948, 115972.75271660631,
                new Vector3(-2530850989.6088376, -1326300735.900742, -5058168983.225359),
                new Vector3(0.0008540398183240754, -0.001968124132617554, 9.290384768410099e-05),
                329.00302854382784);
        refused(0.9999999999975931, 26830923394.801453,
                new Vector3(4398.533324859724, 240.78040676063608, -790.2466404570357),
                new Vector3(-2.2428092228983143, -2334.9762320171494, -723.9279091155514),
                7.132021652809838e-05);
    }

    private static void refused(double fraction, double mu, Vector3 r, Vector3 v, double dt) {
        PropagationResult.Failure failure = assertInstanceOf(PropagationResult.Failure.class,
                new KeplerPropagator(new SolverSettings(64, 0x1p-51, fraction))
                        .propagate(new StateVector(r, v), mu, dt));
        assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, failure.reason());
    }
}
