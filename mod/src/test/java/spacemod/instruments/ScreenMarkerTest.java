package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScreenMarkerTest {
    private static ScreenMarker of(double x, double y, double w) {
        return ScreenMarker.of(x, y, w, 400, 200, 10);
    }

    private static void at(ScreenMarker marker, double x, double y) {
        assertEquals(x, marker.x(), 1e-9);
        assertEquals(y, marker.y(), 1e-9);
    }

    @Test
    void ahead() {
        ScreenMarker centre = of(0, 0, 5);
        assertTrue(centre.onScreen());
        at(centre, 200, 100);
        // Right and up in clip space.
        at(of(1, 1, 2), 300, 50);
    }

    @Test
    void outsideEachEdge() {
        ScreenMarker right = of(3, 0, 1);
        assertFalse(right.onScreen());
        at(right, 390, 100);
        assertEquals(0, right.angle(), 1e-12);
        at(of(-3, 0, 1), 10, 100);
        at(of(0, 3, 1), 200, 10);
        at(of(0, -3, 1), 200, 190);
        assertEquals(Math.PI / 2, of(0, -3, 1).angle(), 1e-12);
    }

    @Test
    void behindPointsTheWayToTurn() {
        ScreenMarker behindRight = of(1, 0, -5);
        assertFalse(behindRight.onScreen());
        at(behindRight, 390, 100);
        at(of(-1, 0, -5), 10, 100);
        at(of(0, 1, -5), 200, 10);
        at(of(0, 0, -5), 200, 190);
        at(of(1e-6, -1e-6, -5), 200, 190);
        at(of(0, 0, 0), 200, 190);
    }
}
