package core03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import org.junit.jupiter.api.Test;
import spacemod.time.UniverseTime;

/** Acceptance criterion 5: R2 in full. */
class TimeTest {
    private static void assertSeconds(double expected, long from, long to) {
        assertEquals(Double.doubleToRawLongBits(expected),
                Double.doubleToRawLongBits(UniverseTime.secondsBetween(from, to)),
                () -> "secondsBetween(" + from + ", " + to + ") expected " + expected
                        + " observed " + UniverseTime.secondsBetween(from, to));
    }

    @Test
    void secondsBetweenKnownValues() {
        assertSeconds(0.0, 0, 0);
        assertSeconds(0.0, -7, -7);
        assertSeconds(0.05, 0, 50_000);
        assertSeconds(-0.05, 50_000, 0);
        assertSeconds(1e-6, -1, 0);
        assertSeconds(2_592_000.0, 0, 2_592_000_000_000L);
        assertSeconds(0.05, 9_000_000_000_000_000_000L, 9_000_000_000_000_050_000L);
        assertSeconds(0.05, -9_000_000_000_000_050_000L, -9_000_000_000_000_000_000L);
    }

    @Test
    void secondsBetweenMatchesTheDefinition() {
        Gen g = new Gen(0xC0350L);
        for (int c = 0; c < 500_000; c++) {
            long from = g.rnd.nextLong() >> (1 + g.rnd.nextInt(63));
            long to = g.rnd.nextLong() >> (1 + g.rnd.nextInt(63));
            assertSeconds(Math.subtractExact(to, from) / 1e6, from, to);
        }
    }

    /** Independent of Java's long-to-double division: the correctly rounded quotient for exact numerators. */
    @Test
    void secondsBetweenIsTheCorrectlyRoundedQuotient() {
        Gen g = new Gen(0xC0351L);
        for (int c = 0; c < 50_000; c++) {
            long diff = (g.rnd.nextLong() >> (11 + g.rnd.nextInt(52)));
            long from = g.rnd.nextLong() >> 2;
            double expected = BigDecimal.valueOf(diff).divide(BigDecimal.valueOf(1_000_000), MathContext.DECIMAL128)
                    .doubleValue();
            assertSeconds(expected, from, from + diff);
        }
    }

    @Test
    void secondsBetweenOverflow() {
        long[][] cases = {
            {-1, Long.MAX_VALUE}, {Long.MIN_VALUE, 0}, {Long.MIN_VALUE, Long.MAX_VALUE},
            {Long.MAX_VALUE, Long.MIN_VALUE}, {1, Long.MIN_VALUE}, {Long.MAX_VALUE, -2},
        };
        for (long[] c : cases) {
            assertThrows(ArithmeticException.class, () -> UniverseTime.secondsBetween(c[0], c[1]),
                    "secondsBetween(" + c[0] + ", " + c[1] + ")");
        }
        assertSeconds(Long.MAX_VALUE / 1e6, 0, Long.MAX_VALUE);
        assertSeconds(Long.MIN_VALUE / 1e6, 0, Long.MIN_VALUE);
    }

    private static void checkPlus(long instant, double seconds) {
        double p = 1e6 * seconds;
        String call = "plusSeconds(" + instant + ", " + seconds + ")";
        if (!(p >= -0x1p63 && p < 0x1p63)) {
            assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(instant, seconds), call);
            return;
        }
        long step = Math.round(p);
        BigDecimal sum = BigDecimal.valueOf(instant).add(BigDecimal.valueOf(step));
        if (sum.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0
                || sum.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) < 0) {
            assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(instant, seconds), call);
        } else {
            assertEquals(sum.longValueExact(), UniverseTime.plusSeconds(instant, seconds), call);
        }
    }

    @Test
    void plusSecondsKnownValues() {
        assertEquals(50_000L, UniverseTime.plusSeconds(0, 0.05));
        assertEquals(2_592_000_000_000L, UniverseTime.plusSeconds(0, 2_592_000.0));
        assertEquals(-50_000L, UniverseTime.plusSeconds(0, -0.05));
        assertEquals(-1_050_000L, UniverseTime.plusSeconds(-1_000_000, -0.05));
        assertEquals(7L, UniverseTime.plusSeconds(7, 0.0));
        assertEquals(7L, UniverseTime.plusSeconds(7, -0.0));
        assertEquals(7L, UniverseTime.plusSeconds(7, Double.MIN_VALUE));
    }

    @Test
    void halvesOfAMicrosecondRoundTowardsPositiveInfinity() {
        int halves = 0;
        for (int odd = -20_001; odd <= 20_001; odd += 2) {
            double seconds = odd / 128.0; // 1e6 * odd / 128 = 7812.5 * odd, exact
            double p = 1e6 * seconds;
            assertTrue(p - Math.floor(p) == 0.5);
            halves++;
            assertEquals((long) Math.floor(p) + 1, UniverseTime.plusSeconds(0, seconds), "seconds " + seconds);
            assertEquals((long) Math.floor(p) + 1 - 10_000_000_000L,
                    UniverseTime.plusSeconds(-10_000_000_000L, seconds), "seconds " + seconds);
        }
        assertEquals(20_002, halves);
    }

    @Test
    void valuesNextToAHalf() {
        for (double target : new double[] {0.5, -0.5, 1.5, -1.5, 2.5, -2.5, 0.49999999999999994, 1e9 + 0.5}) {
            double s = target / 1e6;
            for (int k = 0; k < 6; k++) {
                s = Math.nextDown(s);
            }
            for (int k = 0; k < 13; k++) {
                checkPlus(0, s);
                checkPlus(-3, s);
                checkPlus(1_000_000_007L, s);
                s = Math.nextUp(s);
            }
        }
    }

    @Test
    void plusSecondsMatchesTheDefinition() {
        Gen g = new Gen(0xC0352L);
        for (int c = 0; c < 300_000; c++) {
            long instant = g.rnd.nextLong() >> g.rnd.nextInt(64);
            double seconds = g.logUniform(-9, 13.2);
            checkPlus(instant, g.rnd.nextBoolean() ? seconds : -seconds);
        }
    }

    @Test
    void nonFiniteSeconds() {
        for (double s : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> UniverseTime.plusSeconds(0, s), "seconds " + s);
            assertThrows(IllegalArgumentException.class, () -> UniverseTime.plusSeconds(Long.MAX_VALUE, s));
        }
    }

    @Test
    void productOutsideTheLongRange() {
        double[] big = {Double.MAX_VALUE, -Double.MAX_VALUE, 1e305, -1e305, 1e20, -1e20, 1e13, -1e13};
        for (double s : big) {
            for (long instant : new long[] {0, Long.MIN_VALUE, Long.MAX_VALUE, -1, 1}) {
                assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(instant, s),
                        "plusSeconds(" + instant + ", " + s + ")");
            }
        }
    }

    @Test
    void productsNextToTheEndsOfTheLongRange() {
        for (double end : new double[] {0x1p63, -0x1p63}) {
            boolean inside = false;
            boolean outside = false;
            double s = end / 1e6;
            for (int k = 0; k < 40; k++) {
                s = Math.nextDown(s);
            }
            for (int k = 0; k < 80; k++) {
                double p = 1e6 * s;
                boolean ok = p >= -0x1p63 && p < 0x1p63;
                inside |= ok;
                outside |= !ok;
                for (long instant : new long[] {0, 1, -1, 5000, -5000, Long.MAX_VALUE, Long.MIN_VALUE}) {
                    checkPlus(instant, s);
                }
                s = Math.nextUp(s);
            }
            assertTrue(inside && outside, "the scan must straddle " + end);
        }
    }

    @Test
    void sumOverflow() {
        assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(Long.MAX_VALUE, 1e-6));
        assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(Long.MIN_VALUE, -1e-6));
        assertThrows(ArithmeticException.class, () -> UniverseTime.plusSeconds(Long.MAX_VALUE - 49_999, 0.05));
        assertEquals(Long.MAX_VALUE, UniverseTime.plusSeconds(Long.MAX_VALUE - 50_000, 0.05));
        assertEquals(Long.MIN_VALUE, UniverseTime.plusSeconds(Long.MIN_VALUE + 50_000, -0.05));
    }

    private static void checkInverse(long t0, long t1) {
        assertEquals(t1, UniverseTime.plusSeconds(t0, UniverseTime.secondsBetween(t0, t1)),
                () -> "inverse property, t0=" + t0 + " t1=" + t1);
    }

    @Test
    void inverseOverAGamesLifetime() {
        long max = 1_000_000_000_000_000L;
        Gen g = new Gen(0xC0353L);
        for (long t0 : new long[] {0, -1, 1, Long.MIN_VALUE + max, Long.MAX_VALUE - max}) {
            checkInverse(t0, t0 + max);
            checkInverse(t0, t0 - max);
            checkInverse(t0, t0);
            checkInverse(t0, t0 + max - 1);
            checkInverse(t0, t0 - max + 1);
        }
        for (int c = 0; c < 1_000_000; c++) {
            long t0 = c % 2 == 0 ? g.rnd.nextLong() >> 1 : g.instant();
            long d = c % 3 == 0 ? (long) g.uniform(-max, max) : (long) g.logUniform(0, 15) * (g.rnd.nextBoolean() ? 1 : -1);
            checkInverse(t0, t0 + d);
        }
    }
}
