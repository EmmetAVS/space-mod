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
    void panelText() {
        assertEquals(new TargetText("PlayerB", "50 m", "closing 10.0 m/s"),
                TargetText.of("PlayerB", at(new Vector3(-6, 0, -8))));
        assertEquals("receding 4.0 m/s", TargetText.closing(-4));
        assertEquals("0.0 m/s", TargetText.closing(-0.04));
        assertEquals("0.0 m/s", TargetText.closing(-0.0));
        assertEquals("0 m", TargetText.distance(0));
        assertEquals("9,999 m", TargetText.distance(9999.4));
        assertEquals("10.0 km", TargetText.distance(10_000));
        assertEquals("384,400.3 km", TargetText.distance(384_400_300));
        assertEquals("Craft 01234567", TargetText.craftName(UUID.fromString("01234567-89ab-cdef-0123-456789abcdef")));
    }
}
