package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.Vector3;

class NavigationTextTest {
    private static final NavigationReadout EARTH = new NavigationReadout(
            BodyCatalog.EARTH, 0, 400_000, 7_672.593602, 400_000, 400_000,
            5_544.865949, new Vector3(6_771_008.8, 0, -1));

    @Test
    void printsGroupedReadingsAndNormalizesNegativeZero() {
        assertEquals(List.of("ALTITUDE", "SPEED", "Apoapsis", "Periapsis", "Period", "Fuel",
                        "Body-centered position (km)", "X", "Y", "Z"),
                List.of(NavigationText.ALTITUDE, NavigationText.SPEED, NavigationText.APOAPSIS,
                        NavigationText.PERIAPSIS, NavigationText.PERIOD, NavigationText.FUEL,
                        NavigationText.POSITION, NavigationText.X, NavigationText.Y, NavigationText.Z));
        assertEquals(new NavigationText("400.0 km", "7,672.6 m/s", "400.0 km", "400.0 km",
                "1h 32m 25s", "not modelled", "6,771.0", "0.0", "0.0"),
                NavigationText.of(EARTH, Optional.empty()));
    }

    @Test
    void printsFuelAmountAndOptionalCapacity() {
        assertEquals("1,240 / 2,000 kg (62%)", NavigationText.of(EARTH, Optional.of(new Fuel(1240, 2000))).fuel());
        assertEquals("1,240 kg", NavigationText.of(EARTH, Optional.of(new Fuel(1240, 0))).fuel());
        assertEquals("200 / 200 kg (100%), infinite fuel",
                NavigationText.of(EARTH, Optional.of(new Fuel(200, 200, true))).fuel());
    }

    @Test
    void roundsPeriodToSecondsIncludingDayCarry() {
        assertEquals("1h 57m 47s", withPeriod(7_067.459728));
        assertEquals("5h 55m 25s", withPeriod(21_325.392974));
        assertEquals("1d 0h 0m 0s", withPeriod(86_399.7));
        assertEquals("2d 6h 9m 12s", withPeriod(194_952));
    }

    @Test
    void printsOpenApoapsisAndPeriod() {
        NavigationText text = NavigationText.of(new NavigationReadout(
                BodyCatalog.EARTH, 0, 400_000, 11_000, 400_000, Double.POSITIVE_INFINITY,
                Double.POSITIVE_INFINITY, EARTH.position()), Optional.empty());
        assertEquals("open", text.apoapsis());
        assertEquals("open", text.period());
    }

    @Test
    void namesCentralBodiesAndFallsBackToTheIdSuffix() {
        assertEquals("Earth", NavigationText.bodyName(BodyCatalog.EARTH));
        assertEquals("Moon", NavigationText.bodyName(BodyCatalog.MOON));
        assertEquals("Sun", NavigationText.bodyName(BodyCatalog.SUN));
        assertEquals("Unknown", NavigationText.bodyName("other:unknown"));
    }

    private static String withPeriod(double period) {
        return NavigationText.of(new NavigationReadout(EARTH.body(), EARTH.t(),
                EARTH.altitudeMetres(), EARTH.speedMetresPerSecond(), EARTH.periapsisAltitudeMetres(),
                EARTH.apoapsisAltitudeMetres(), period, EARTH.position()), Optional.empty()).period();
    }
}
