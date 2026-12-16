package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class NavigationReadoutTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();

    @Test
    void circularEarth() {
        checkOrbit(BodyCatalog.EARTH, 6_771_008.8, 7_672.593602, 400_000, 400_000, 5_544.865949);
    }

    @Test
    void circularMoon() {
        checkOrbit(BodyCatalog.MOON, 1_837_400, 1_633.504134, 100_000, 100_000, 7_067.459728);
    }

    @Test
    void eccentricEarthAtPeriapsis() {
        checkOrbit(BodyCatalog.EARTH, 6_871_008.8, 9_593.8586, 500_000, 19_999_999.480, 21_325.392974);
    }

    @Test
    void openOrbitHasNoApoapsisOrPeriod() {
        checkOrbit(BodyCatalog.EARTH, 7_000_000, 11_000, 628_991.2, Double.POSITIVE_INFINITY,
                Double.POSITIVE_INFINITY);
    }

    @Test
    void positionIsTheOriginalAstronomicalVector() {
        Vector3 position = new Vector3(1_200_000, -1_300_000, 700_000);
        AstroState state = new AstroState(BodyCatalog.MOON, 465_000,
                new StateVector(position, new Vector3(1100, 1000, 0)));
        assertEquals(position, NavigationReadout.of(CATALOG, state).position());
    }

    private static void checkOrbit(String body, double radius, double speed, double periapsis,
            double apoapsis, double period) {
        // Tangential state at periapsis; references use v² = μ(2/r − 1/a) and Kepler's third law.
        AstroState state = new AstroState(body, 150_000,
                new StateVector(new Vector3(radius, 0, 0), new Vector3(0, speed, 0)));
        NavigationReadout result = NavigationReadout.of(CATALOG, state);
        assertEquals(body, result.body());
        assertEquals(150_000, result.t());
        assertEquals(periapsis, result.altitudeMetres(), 1);
        assertEquals(speed, result.speedMetresPerSecond(), 0.001);
        assertEquals(periapsis, result.periapsisAltitudeMetres(), 1);
        assertEquals(apoapsis, result.apoapsisAltitudeMetres(), 1);
        assertEquals(period, result.periodSeconds(), 0.01);
        assertEquals(new Vector3(radius, 0, 0), result.position());
    }
}
