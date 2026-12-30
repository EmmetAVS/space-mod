package world01.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VeilTest {
    @Test
    void bothCrossingsLieWhereOnlyTheSurfaceSkyIsSeen() {
        Rule.Limits limits = Rule.Limits.RMAP_5;
        for (double height : new double[] {0, limits.early(), limits.down(), limits.up()}) {
            assertEquals(1, Veil.opacity(height), height + " m");
        }
    }

    @Test
    void itFadesWithoutAStepAndIsGoneAtTheEnd() {
        double before = 1;
        for (double height = Veil.FROM; height <= Veil.TO; height += 12.5) { // A tick at 250 m/s.
            double now = Veil.opacity(height);
            assertTrue(now <= before && before - now < 0.003, height + " m: " + before + " to " + now);
            before = now;
        }
        assertEquals(0, Veil.opacity(Veil.TO));
        assertEquals(0, Veil.opacity(400_000));
    }

    @Test
    void theRingsGoFromTheZenithToFogJustAboveTheHorizon() {
        double end = 160;
        assertEquals(Math.PI / 2, Veil.elevation(Veil.ring(0, 24, end)), 1e-12);
        double before = Math.PI;
        for (int i = 0; i <= 24; i++) {
            double elevation = Veil.elevation(Veil.ring(i, 24, end));
            assertTrue(elevation < before && elevation > 0);
            before = elevation;
        }
        assertEquals(1, Veil.fog(Veil.ring(24, 24, end), end));
        assertEquals(6.3, Math.toDegrees(before), 0.1);
    }

    @Test
    void somethingFarKeepsItsAngleAndComesWithinReach() {
        double reach = Far.reach(10);
        assertEquals(128, reach);
        assertEquals(1, Far.scale(127, reach));
        assertEquals(1, Far.scale(128, reach));
        double scale = Far.scale(2500, reach);
        assertEquals(128, 2500 * scale, 1e-9);
        assertEquals(13 / 2500.0, 13 * scale / (2500 * scale), 1e-12);
    }
}
