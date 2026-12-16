package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DisplayClockTest {
    private final DisplayClock clock = new DisplayClock();
    private long server = 10_000_000;

    /** One client tick after the server's clock moved by {@code micros}. */
    private void tick(long micros) {
        server += micros;
        clock.tick(server);
    }

    private void settle() {
        clock.tick(server);
        for (int i = 0; i < 200; i++) {
            tick(50_000);
        }
    }

    @Test
    void steadyTicksAreCloseBehindAndSmooth() {
        clock.tick(server);
        long previous = clock.at(1);
        for (int i = 0; i < 400; i++) {
            tick(50_000);
            assertEquals(previous, clock.at(0), "a step between ticks");
            long advance = clock.at(1) - clock.at(0);
            assertTrue(advance >= 40_000 && advance <= 60_000, "advanced " + advance);
            assertTrue(clock.at(0.5f) > clock.at(0) && clock.at(0.5f) < clock.at(1));
            assertTrue(server - clock.at(0) <= 250_000 && clock.at(1) <= server);
            previous = clock.at(1);
        }
    }

    @Test
    void jitteredArrivalNeverRunsBackwardsOrStalls() {
        settle();
        long previous = clock.at(1);
        for (int i = 0; i < 400; i++) {
            tick(i % 2 == 0 ? 100_000 : 0);
            assertEquals(previous, clock.at(0));
            assertTrue(clock.at(1) - clock.at(0) >= 25_000, "stalled");
            assertTrue(Math.abs(server - clock.at(1)) <= 250_000);
            previous = clock.at(1);
        }
    }

    @Test
    void aFreezeStopsItWithinHalfASecondAtTheClocksValue() {
        settle();
        long previous = clock.at(1);
        for (int i = 0; i < 10; i++) {
            tick(0);
            assertTrue(clock.at(0) >= previous && clock.at(1) >= clock.at(0));
            previous = clock.at(1);
        }
        for (int i = 0; i < 200; i++) {
            tick(0);
            assertEquals(server, clock.at(0));
            assertEquals(server, clock.at(1));
        }
    }

    @Test
    void resumesWithoutGoingBackwards() {
        settle();
        for (int i = 0; i < 100; i++) {
            tick(0);
        }
        long previous = clock.at(1);
        for (int i = 0; i < 100; i++) {
            tick(50_000);
            assertEquals(previous, clock.at(0));
            assertTrue(clock.at(1) > clock.at(0));
            assertTrue(server - clock.at(0) <= 250_000);
            previous = clock.at(1);
        }
    }

    @Test
    void aLargeJumpIsTakenAtOnce() {
        settle();
        tick(1_386_200_000L);
        assertEquals(server, clock.at(0));
        assertEquals(server, clock.at(1));
    }

    @Test
    void aClockThatWentBackIsFollowed() {
        settle();
        tick(-3_000_000);
        assertEquals(server, clock.at(1));
    }

    @Test
    void aSmallJumpIsMadeUpWithinASecond() {
        settle();
        tick(380_000);
        for (int i = 0; i < 20; i++) {
            tick(50_000);
        }
        assertTrue(server - clock.at(1) <= 250_000);
    }

    @Test
    void resetTakesTheNextValue() {
        settle();
        clock.reset();
        clock.tick(77);
        assertEquals(77, clock.at(1));
    }
}
