package spacemod.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Random;
import org.junit.jupiter.api.Test;

class UniverseTimeTest {

    @Test
    void workedExamples() {
        assertEquals(50_000L, UniverseTime.plusSeconds(0, 0.05));
        assertEquals(2_592_000_000_000L, UniverseTime.plusSeconds(0, 30 * 86400.0));
        assertEquals(2_592_000.0, UniverseTime.secondsBetween(0, 2_592_000_000_000L));
        assertEquals(-0.05, UniverseTime.secondsBetween(-10_000, -60_000));
    }

    @Test
    void halvesRoundAsMathRound() {
        for (double micros : new double[] {0.5, -0.5, 1.5, -1.5, 2.5, -2.5}) {
            double seconds = micros / 1e6;
            assertEquals(7 + Math.round(1e6 * seconds), UniverseTime.plusSeconds(7, seconds));
        }
    }

    @Test
    void overflowAndNonFinite() {
        assertThrows(ArithmeticException.class,
                () -> UniverseTime.secondsBetween(-1, Long.MAX_VALUE));
        assertThrows(ArithmeticException.class,
                () -> UniverseTime.secondsBetween(1, Long.MIN_VALUE));
        assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(0, 1e19));
        assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(0, -1e19));
        assertThrows(ArithmeticException.class,
                () -> UniverseTime.plusSeconds(0, Double.MAX_VALUE));
        assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(Long.MAX_VALUE, 1));
        assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(Long.MIN_VALUE, -1));
        for (double bad : new double[] {
                Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> UniverseTime.plusSeconds(0, bad));
        }
    }

    @Test
    void inverseOverAGameLifetime() {
        Random random = new Random(3);
        for (int i = 0; i < 1_000_000; i++) {
            long t0 = random.nextLong(-10_000_000_000_000_000L, 10_000_000_000_000_000L);
            long d = (long) Math.pow(10, 15 * random.nextDouble());
            long t1 = random.nextBoolean() ? t0 + d : t0 - d;
            assertEquals(t1, UniverseTime.plusSeconds(t0, UniverseTime.secondsBetween(t0, t1)));
        }
        long max = 1_000_000_000_000_000L;
        assertEquals(max, UniverseTime.plusSeconds(0, UniverseTime.secondsBetween(0, max)));
        assertEquals(-max, UniverseTime.plusSeconds(0, UniverseTime.secondsBetween(0, -max)));
    }
}
