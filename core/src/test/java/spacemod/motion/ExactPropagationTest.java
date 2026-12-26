package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.MicrosecondPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** CORE-11 R2. */
@SuppressWarnings("deprecation") // the former 30-day hops
class ExactPropagationTest {
    private static final double MU = 3.98600435507e14;
    private static final StateVector LEO = new StateVector(
            new Vector3(6_771_008.8, 0, 0), new Vector3(0, 6750, 3650));

    @Test
    void theTwoPartsAddUpToTheExactDuration() {
        Random random = new Random(2);
        for (int i = 0; i < 200_000; i++) {
            long micros = i % 2 == 0 ? random.nextLong()
                    : random.nextLong() >> random.nextInt(63);
            double hi = MicrosecondPropagation.seconds(micros);
            double lo = MicrosecondPropagation.remainder(micros);
            BigDecimal exact = BigDecimal.valueOf(micros, 6);
            double error = new BigDecimal(hi).add(new BigDecimal(lo)).subtract(exact)
                    .round(MathContext.DECIMAL64).doubleValue();
            assertTrue(Math.abs(error) <= 1e-15 * Math.ulp(hi) * 0x1p53, () -> micros + " " + error);
            assertTrue(Math.abs(new BigDecimal(hi).subtract(exact).doubleValue()) <= Math.ulp(hi),
                    () -> "elapsed time of " + micros);
        }
    }

    @Test
    void exactDurationsGiveThePropagatorsResultBitForBit() {
        KeplerPropagator propagator = new KeplerPropagator();
        for (long micros : new long[] {0, 500_000, 1_000_000, -7_000_000,
                HopCoast.HOP_MICROS, -HopCoast.HOP_MICROS, 100 * HopCoast.HOP_MICROS,
                (1L << 53) / 1_000_000 * 1_000_000, 9_223_372_000_000L * 1_000_000}) {
            assertEquals(propagator.propagate(LEO, MU, micros / 1e6).toString(),
                    ExactPropagation.propagate(LEO, MU, micros).toString(), "micros " + micros);
        }
    }

    @Test
    void otherDurationsKeepTheRemainder() {
        // 29 days and one microsecond: the double nearest it is up to 2.3e-10 s away.
        long micros = 2_505_600_000_001L;
        double hi = micros / 1e6;
        double lo = Math.fma(-hi, 1e6, micros) / 1e6;
        PropagationResult.Success coarse =
                (PropagationResult.Success) new KeplerPropagator().propagate(LEO, MU, hi);
        PropagationResult.Success exact =
                (PropagationResult.Success) ExactPropagation.propagate(LEO, MU, micros);
        assertTrue(lo != 0);
        assertEquals(hi, exact.elapsedTime());
        assertEquals(coarse.diagnostics(), exact.diagnostics());
        Vector3 moved = exact.state().position().minus(coarse.state().position());
        assertTrue(moved.minus(coarse.state().velocity().scale(lo)).norm() < 2e-9, moved::toString);
    }

    @Test
    void failuresAreThePropagators() {
        StateVector radial = new StateVector(new Vector3(7e6, 0, 0), new Vector3(1, 0, 0));
        PropagationResult.Failure failure =
                (PropagationResult.Failure) ExactPropagation.propagate(radial, MU, 2_505_600_000_001L);
        assertEquals(new KeplerPropagator().propagate(radial, MU, 2_505_600_000_001L / 1e6), failure);
        assertThrows(NullPointerException.class, () -> ExactPropagation.propagate(null, MU, 1));
    }
}
