package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TrackedSetTest {
    private final TrackedSet<String> set = new TrackedSet<>();

    @Test
    void channelsAreTheLowestFreeAndKept() {
        List.of("a", "b", "c").forEach(set::mark);
        set.unmark("b");
        assertEquals(2, set.channelOf("c"));
        set.mark("d");
        assertEquals(1, set.channelOf("d"));
        set.mark("d");
        assertEquals(3, set.entries().size());
    }

    @Test
    void theNinthChangesNothing() {
        for (int i = 0; i < 8; i++) {
            assertTrue(set.mark("c" + i));
        }
        assertFalse(set.mark("ninth"));
        assertFalse(set.makePrimary("ninth"));
        assertEquals(8, set.entries().size());
        assertEquals("c0", set.primary().orElseThrow());
        assertTrue(set.makePrimary("c5"));
    }

    @Test
    void thePrimaryPassesToTheLowestChannel() {
        assertEquals(-1, set.primaryChannel());
        set.mark("a");
        set.mark("b");
        assertEquals("a", set.primary().orElseThrow());
        set.makePrimary("c");
        assertEquals(2, set.primaryChannel());
        set.unmark("b");
        assertEquals("c", set.primary().orElseThrow());
        set.unmark("c");
        assertEquals("a", set.primary().orElseThrow());
        set.clear();
        assertTrue(set.isEmpty() && set.primary().isEmpty());
    }
}
