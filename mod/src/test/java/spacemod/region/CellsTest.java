package spacemod.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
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

    // REGION-04 R4 (CR-3): what is on the block grid stays on it in a recentring and a split.
    @Test
    void anAnchorBesideTheCentreMovesWhatArrivesByWholeBlocks() {
        Cell from = new Cell(1, 0);
        RegionFrame source = new RegionFrame(from.anchor().plus(new Vector3(0.25, -0.375, 0.125)),
                state(7_000_000, 0, 7_500));
        Random random = new Random(1);
        for (int n = 0; n < 1000; n++) {
            AstroState origin = state(7_000_000 + random.nextDouble() * 500 - 250,
                    random.nextDouble() * 500 - 250, 7_500 + random.nextDouble());
            Cell into = n % 2 == 0 ? from : new Cell(-3, 2);
            Vector3 anchor = into.anchor(source, origin);
            Vector3 beside = anchor.minus(into.anchor());
            assertTrue(Math.abs(beside.x()) <= 0.5 && Math.abs(beside.y()) <= 0.5 && Math.abs(beside.z()) <= 0.5,
                    beside.toString());
            Vector3 place = source.anchor().plus(new Vector3(17.5, 3.03125, -40));
            Vector3 moved = new RegionFrame(anchor, origin)
                    .toNative(source.toAstro(new NativeState(place, Vector3.ZERO))).position().minus(place);
            assertEquals(Math.rint(moved.x()), moved.x(), 1e-6);
            assertEquals(Math.rint(moved.y()), moved.y(), 1e-6);
            assertEquals(Math.rint(moved.z()), moved.z(), 1e-6);
        }
    }

    private static AstroState state(double x, double y, double along) {
        return new AstroState(BodyCatalog.EARTH, 0, new StateVector(new Vector3(x, y, 0), new Vector3(0, along, 0)));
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
