package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import spacemod.orbit.Vector3;

class TargetReadoutTest {
    private static TargetReadout at(Vector3 velocity) {
        return TargetReadout.of(new Vector3(30, 0, 40), velocity);
    }

    @Test
    void distanceAndClosingSpeed() {
        assertEquals(new TargetReadout(50, 10), at(new Vector3(-6, 0, -8)));
        assertEquals(new TargetReadout(50, -10), at(new Vector3(6, 0, 8)));
        assertEquals(0, at(new Vector3(-8, 0, 6)).closingSpeed(), 1e-12);
        assertEquals(0, at(new Vector3(0, 9, 0)).closingSpeed(), 1e-12);
        assertEquals(new TargetReadout(0, 0), TargetReadout.of(Vector3.ZERO, new Vector3(1, 2, 3)));
    }

    @Test
    void distancesAtTheirBoundaries() {
        assertEquals("0 m", TargetText.distance(0));
        assertEquals("347 m", TargetText.distance(347.2));
        assertEquals("5,200 m", TargetText.distance(5200));
        assertEquals("9,999 m", TargetText.distance(9999.4));
        assertEquals("10.0 km", TargetText.distance(9999.6));
        assertEquals("41.0 km", TargetText.distance(41_000));
        assertEquals("99.9 km", TargetText.distance(99_949));
        assertEquals("100 km", TargetText.distance(99_960));
        assertEquals("7,130 km", TargetText.distance(7_130_000));
        assertEquals("384,400 km", TargetText.distance(384_400_300));
    }

    @Test
    void closingSpeedsAndNames() {
        assertEquals("+1.8", TargetText.closing(1.8));
        assertEquals("-0.8", TargetText.closing(-0.8));
        assertEquals("+1,240.0", TargetText.closing(1240));
        assertEquals("0.0", TargetText.closing(-0.04));
        assertEquals("0.0", TargetText.closing(-0.0));
        String craft = TargetText.craftName(UUID.fromString("01234567-89ab-cdef-0123-456789abcdef"));
        assertEquals("Craft 01234567", craft);
        assertEquals("01234567", TargetText.shortName(craft));
        assertEquals("PlayerB", TargetText.shortName("PlayerB"));
    }
}
