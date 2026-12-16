package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.Vector3;

class NavigationLinesTest {
    private static final String ID = "1a2b3c4d";
    private static final NavigationReadout EARTH = new NavigationReadout(
            BodyCatalog.EARTH, 0, 400_000, 7_672.593602, 400_000, 400_000,
            5_544.865949, new Vector3(6_771_008.8, 0, -1));

    @Test
    void printsGroupedReadingsWithLabelsAndUnits() {
        assertEquals(List.of(
                "NAV 1a2b3c4d  Earth",
                "ALT        400.0 km",
                "SPEED   7,672.6 m/s",
                "Ap         400.0 km",
                "Pe         400.0 km",
                "PERIOD   1h 32m 25s",
                "FUEL   not modelled",
                "POS X    6,771.0 km",
                "POS Y        0.0 km",
                "POS Z        0.0 km"), NavigationLines.values(ID, EARTH, Optional.empty()));
    }

    @Test
    void printsFuelAmountAndOptionalCapacity() {
        assertTrue(NavigationLines.values(ID, EARTH, Optional.of(new Fuel(1240, 2000)))
                .contains("FUEL   1,240 / 2,000 kg (62%)"));
        assertTrue(NavigationLines.values(ID, EARTH, Optional.of(new Fuel(1240, 0)))
                .contains("FUEL       1,240 kg"));
    }

    @Test
    void roundsPeriodToSecondsIncludingDayCarry() {
        assertTrue(withPeriod(7_067.459728).contains("PERIOD   1h 57m 47s"));
        assertTrue(withPeriod(21_325.392974).contains("PERIOD   5h 55m 25s"));
        assertTrue(withPeriod(86_399.7).contains("PERIOD  1d 0h 0m 0s"));
        assertTrue(withPeriod(194_952).contains("PERIOD 2d 6h 9m 12s"));
    }

    @Test
    void printsOpenApoapsisAndPeriod() {
        List<String> lines = NavigationLines.values(ID, new NavigationReadout(
                BodyCatalog.EARTH, 0, 400_000, 11_000, 400_000, Double.POSITIVE_INFINITY,
                Double.POSITIVE_INFINITY, EARTH.position()), Optional.empty());
        assertEquals("Ap             open", lines.get(3));
        assertEquals("PERIOD         open", lines.get(5));
        assertFalse(lines.toString().contains("Infinity"));
    }

    @Test
    void printsNotOrbitingAndUnavailableStates() {
        assertEquals(List.of("NAV " + ID, "NOT IN ORBIT"), NavigationLines.notOrbiting(ID));
        assertEquals(List.of("NAV " + ID + "  Moon", "NO ORBIT STATE"),
                NavigationLines.unavailable(ID, BodyCatalog.MOON));
        assertEquals("NAV " + ID + "  Sun", NavigationLines.unavailable(ID, BodyCatalog.SUN).getFirst());
        assertEquals("NAV " + ID + "  Unknown", NavigationLines.unavailable(ID, "other:unknown").getFirst());
    }

    private static List<String> withPeriod(double period) {
        return NavigationLines.values(ID, new NavigationReadout(EARTH.body(), EARTH.t(),
                EARTH.altitudeMetres(), EARTH.speedMetresPerSecond(), EARTH.periapsisAltitudeMetres(),
                EARTH.apoapsisAltitudeMetres(), period, EARTH.position()), Optional.empty());
    }
}
