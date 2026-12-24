package spacemod.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import spacemod.orbit.Vector3;
import spacemod.region.Cells.Cell;

class CellsTest {
    @Test
    void aCellIsTheSquareAroundItsCentre() {
        assertEquals(Cell.PARKING, Cells.of(0, 0));
        assertEquals(Cell.PARKING, Cells.of(-50_000, 49_999.99));
        assertEquals(new Cell(1, 0), Cells.of(50_000, 0));
        assertEquals(new Cell(-1, -1), Cells.of(-50_000.01, -149_999));
        assertTrue(new Cell(2, -3).contains(200_010, -300_010));
        assertFalse(new Cell(2, -3).contains(250_000, -300_000));
    }

    @Test
    void anchorsAreWithinABlockOfTheCentreAtY128() {
        Vector3 anchor = new Cell(-2, 7).anchor();
        assertEquals(-200_000, anchor.x(), 1);
        assertEquals(700_000, anchor.z(), 1);
        assertEquals(128, anchor.y());
        assertEquals(new Cell(-2, 7), Cells.of(anchor));
    }

    @Test
    void theNearestRingWithAFreeCellIsUsed() {
        Set<Cell> taken = new HashSet<>();
        for (int n = 0; n < 8 + 16 + 24; n++) {
            Cell cell = Cells.nearest(c -> !taken.contains(c));
            int ring = Math.max(Math.abs(cell.i()), Math.abs(cell.j()));
            assertEquals(n < 8 ? 1 : n < 24 ? 2 : 3, ring);
            assertTrue(taken.add(cell), "a cell was given twice");
        }
        taken.remove(new Cell(1, 1));
        assertEquals(new Cell(1, 1), Cells.nearest(c -> !taken.contains(c)));
    }
}
