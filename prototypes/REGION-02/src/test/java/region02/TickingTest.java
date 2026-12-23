package region02;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TickingTest {
    @Test
    void aCraftThatHasNeverTickedHasNotBeenPlacedByItsOwnTick() {
        assertFalse(Ticking.ticked(null, 0));
    }

    @Test
    void aCraftFirstSeenAfterTickingHasBeen() {
        assertTrue(Ticking.ticked(null, 7));
    }

    @Test
    void aCountThatMovedMeansItTicked() {
        assertTrue(Ticking.ticked(4, 5));
    }

    @Test
    void aCountThatDidNotMoveMeansItDidNot() {
        assertFalse(Ticking.ticked(5, 5));
    }
}
