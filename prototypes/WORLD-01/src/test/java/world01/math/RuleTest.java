package world01.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static world01.math.Rule.Side.SPACE;
import static world01.math.Rule.Side.SURFACE;

import org.junit.jupiter.api.Test;

class RuleTest {
    private static final Rule.Limits L = Rule.Limits.RMAP_5;

    @Test
    void edges() {
        assertEquals(SURFACE, Rule.next(SURFACE, Math.nextDown(3000.0), 150, L));
        assertEquals(SPACE, Rule.next(SURFACE, 3000, 0, L));
        assertEquals(SURFACE, Rule.next(SURFACE, 400, 250, L));
        assertEquals(SPACE, Rule.next(SURFACE, Math.nextUp(400.0), Math.nextUp(150.0), L));
        assertEquals(SURFACE, Rule.next(SURFACE, 401, 150, L));
        assertEquals(SPACE, Rule.next(SPACE, 2500, 0, L));
        assertEquals(SURFACE, Rule.next(SPACE, Math.nextDown(2500.0), Math.nextDown(150.0), L));
        assertEquals(SPACE, Rule.next(SPACE, 100, 150, L));
    }

    @Test
    void hoveringBetweenTheHeightsNeverCrossesTwice() {
        for (Rule.Side start : Rule.Side.values()) {
            Rule.Side side = start;
            int crossings = 0;
            for (int i = 0; i < 10_000; i++) {
                double height = 2750 + 249 * Math.sin(i / 7.0);
                Rule.Side next = Rule.next(side, height, 100 * Math.abs(Math.sin(i / 3.0)), L);
                crossings += next == side ? 0 : 1;
                side = next;
            }
            assertEquals(0, crossings);
        }
    }

    /** RMAP-5 gives the heights a gap but not the speed: level flight near 150 m/s flips. The report says so. */
    @Test
    void theSpeedLimitHasNoGap() {
        Rule.Side side = SURFACE;
        int crossings = 0;
        for (int i = 0; i < 100; i++) {
            Rule.Side next = Rule.next(side, 1000, i % 2 == 0 ? 150.1 : 149.9, L);
            crossings += next == side ? 0 : 1;
            side = next;
        }
        assertEquals(100, crossings);
    }
}
