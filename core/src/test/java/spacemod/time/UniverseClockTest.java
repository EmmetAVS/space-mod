package spacemod.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class UniverseClockTest {
    @Test
    void startsAtZero() {
        assertEquals(0L, new UniverseClock().micros());
    }

    @Test
    void oneNormalTickIsFiftyThousandMicros() {
        UniverseClock clock = new UniverseClock();
        clock.advance(UniverseClock.NORMAL_TICK_MICROS);
        assertEquals(50_000L, clock.micros());
    }

    @Test
    void advancesSumExactly() {
        UniverseClock clock = new UniverseClock();
        clock.advance(1);
        clock.advance(50_000);
        clock.advance(7);
        assertEquals(50_008L, clock.micros());
    }

    @Test
    void refusesNonPositiveSteps() {
        UniverseClock clock = UniverseClock.ofMicros(123);
        for (long step : new long[] {0, -1, -50_000, Long.MIN_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> clock.advance(step));
            assertEquals(123L, clock.micros());
        }
    }

    @Test
    void refusesOverflowWithoutChange() {
        UniverseClock clock = UniverseClock.ofMicros(Long.MAX_VALUE - 49_999);
        assertThrows(
                ArithmeticException.class, () -> clock.advance(UniverseClock.NORMAL_TICK_MICROS));
        assertEquals(Long.MAX_VALUE - 49_999, clock.micros());
        clock.advance(49_999);
        assertEquals(Long.MAX_VALUE, clock.micros());
    }

    @Test
    void roundTripsThroughLong() {
        for (long value : new long[] {0, 1, 50_000, (1L << 53) + 1, Long.MAX_VALUE}) {
            assertEquals(value, UniverseClock.ofMicros(value).micros());
        }
    }

    @Test
    void refusesNegativeSavedValue() {
        assertThrows(IllegalArgumentException.class, () -> UniverseClock.ofMicros(-1));
    }
}
