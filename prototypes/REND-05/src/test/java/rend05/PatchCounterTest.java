package rend05;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import rend05.view.PatchCounter;

class PatchCounterTest {
    private static List<PatchCounter.Patch> find(int[]... boxes) {
        return PatchCounter.find(100, 60, (x, y) -> {
            for (int[] b : boxes) {
                if (x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3]) {
                    return true;
                }
            }
            return false;
        });
    }

    @Test
    void oneCraft() {
        List<PatchCounter.Patch> patches = find(new int[] {10, 20, 8, 4});
        assertEquals(1, patches.size());
        assertEquals(14, patches.get(0).x(), 1e-9);
        assertEquals(22, patches.get(0).y(), 1e-9);
        assertEquals(32, patches.get(0).pixels());
    }

    @Test
    void twoCraft() {
        assertEquals(2, find(new int[] {10, 20, 8, 4}, new int[] {26, 20, 8, 4}).size());
        assertEquals(2, find(new int[] {10, 20, 8, 4}, new int[] {10, 28, 8, 4}).size());
    }

    @Test
    void none() {
        assertEquals(0, find().size());
    }

    @Test
    void oneCraftDividedByItsWindows() {
        // Gaps of 3 pixels are joined; a point of 2 pixels is found.
        assertEquals(1, find(new int[] {10, 20, 8, 3}, new int[] {10, 26, 8, 3}, new int[] {21, 20, 3, 9}).size());
        assertEquals(1, find(new int[] {50, 30, 2, 2}).size());
    }

    @Test
    void magentaAtAnyBrightnessAndNothingElse() {
        assertTrue(PatchCounter.magenta(220, 10, 220));
        assertTrue(PatchCounter.magenta(60, 5, 70));
        assertFalse(PatchCounter.magenta(220, 220, 220));
        assertFalse(PatchCounter.magenta(20, 40, 120));
        assertFalse(PatchCounter.magenta(5, 0, 5));
    }
}
