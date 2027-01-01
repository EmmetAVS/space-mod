package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.instruments.LostLines.Line;

class LostLinesTest {
    private final LostLines lost = new LostLines();

    private void ticks(int count, boolean visible) {
        for (int i = 0; i < count; i++) {
            lost.tick(visible);
        }
    }

    @Test
    void aLineStaysFiveSecondsOfBeingSeen() {
        lost.add(2, "PlayerB");
        ticks(1000, false);
        ticks(99, true);
        assertEquals(List.of(new Line(2, "PlayerB")), lost.lines());
        ticks(1000, false);
        ticks(1, true);
        assertTrue(lost.lines().isEmpty());
    }

    @Test
    void eachLineHasItsOwnTime() {
        lost.add(0, "a");
        ticks(60, true);
        // The channel may be taken again and lost again.
        lost.add(0, "b");
        ticks(40, true);
        assertEquals(List.of(new Line(0, "b")), lost.lines());
        ticks(60, true);
        assertTrue(lost.lines().isEmpty());
        lost.add(1, "c");
        lost.clear();
        assertTrue(lost.lines().isEmpty());
    }
}
