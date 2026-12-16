package spacemod.bodies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static spacemod.bodies.BodyCatalog.EARTH;
import static spacemod.bodies.BodyCatalog.MOON;
import static spacemod.bodies.BodyCatalog.SUN;

import org.junit.jupiter.api.Test;
import spacemod.frames.BodyAxes;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseClock;

class BodyRotationTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final double EARTH_PERIOD = 86_400 / 1.00273781191135448;
    private static final double MOON_PERIOD = 2_371_843.623348489;
    private static final double SUN_PERIOD = 25.38 * 86_400;
    private static final double TILT = Math.toRadians(23.439291111);

    @Test
    void catalogAxesMatchTheModelAcrossTheTimeRange() {
        for (long t : new long[] {-1_000_000_000_000_000L, -92_071_139_144L, 0,
                8_478_123_456L, 1_000_000_000_000_000L}) {
            checkAxes(EARTH, t, EARTH_PERIOD, 0, TILT);
            checkAxes(MOON, t, MOON_PERIOD, 38.5, 0);
            checkAxes(SUN, t, SUN_PERIOD, 0, 0);
        }
        assertThrows(IllegalArgumentException.class, () -> CATALOG.axes("unknown", 0));
        assertThrows(NullPointerException.class, () -> CATALOG.axes(null, 0));
    }

    private static void checkAxes(String id, long t, double period, double longitude, double tilt) {
        double seconds = t / 1e6;
        double phase = 2 * Math.PI * Math.IEEEremainder(seconds, period) / period
                + Math.toRadians(longitude);
        double s = Math.sin(phase);
        double c = Math.cos(phase);
        double sinTilt = Math.sin(tilt);
        double cosTilt = Math.cos(tilt);
        BodyAxes basis = CATALOG.axes(id, t);
        assertDirection(new Vector3(c, s * cosTilt, -s * sinTilt), basis.primeMeridian());
        assertDirection(new Vector3(-s, c * cosTilt, -c * sinTilt), basis.east());
        assertDirection(new Vector3(0, sinTilt, cosTilt), basis.pole());
        assertEquals(1, basis.east().norm(), 1e-14);
        assertEquals(1, basis.primeMeridian().norm(), 1e-14);
        assertEquals(1, basis.pole().norm(), 1e-14);
        assertEquals(0, basis.primeMeridian().cross(basis.east()).minus(basis.pole()).norm(),
                1e-14);
    }

    @Test
    void earthTurnsEastAndEarthAndMoonReturnAfterOnePeriod() {
        BodyAxes earth = CATALOG.axes(EARTH, 0);
        assertDirection(earth.east(), CATALOG.axes(EARTH, Math.round(EARTH_PERIOD * 250_000))
                .primeMeridian());
        checkFullTurn(EARTH, EARTH_PERIOD);
        checkFullTurn(MOON, MOON_PERIOD);
    }

    private static void checkFullTurn(String id, double period) {
        BodyAxes start = CATALOG.axes(id, 0);
        BodyAxes end = CATALOG.axes(id, Math.round(period * 1e6));
        assertDirection(start.primeMeridian(), end.primeMeridian());
        assertDirection(start.east(), end.east());
        assertDirection(start.pole(), end.pole());
    }

    @Test
    void lunarNearSideFacesEarthWithOpticalLibration() {
        double minLongitude = 0;
        double maxLongitude = 0;
        double minLatitude = 0;
        double maxLatitude = 0;
        for (int sample = 0; sample <= 36_000; sample++) {
            long t = Math.round(3 * MOON_PERIOD * 1e6 * sample / 36_000);
            BodyAxes moon = CATALOG.axes(MOON, t);
            Vector3 toEarth = CATALOG.state(MOON, t).position().scale(-1);
            double x = moon.primeMeridian().dot(toEarth);
            double y = moon.east().dot(toEarth);
            double z = moon.pole().dot(toEarth);
            double longitude = Math.toDegrees(Math.atan2(y, x));
            double latitude = Math.toDegrees(Math.atan2(z, Math.hypot(x, y)));
            double fromPrime = Math.toDegrees(Math.atan2(Math.hypot(y, z), x));
            assertTrue(Math.abs(longitude) <= 6.5, "longitude " + longitude + " at " + t);
            assertTrue(Math.abs(latitude) <= 5.2, "latitude " + latitude + " at " + t);
            assertTrue(fromPrime <= 8, "angle from prime meridian " + fromPrime + " at " + t);
            minLongitude = Math.min(minLongitude, longitude);
            maxLongitude = Math.max(maxLongitude, longitude);
            minLatitude = Math.min(minLatitude, latitude);
            maxLatitude = Math.max(maxLatitude, latitude);
        }
        assertTrue(minLongitude < 0 && maxLongitude > 0);
        assertTrue(minLatitude < 0 && maxLatitude > 0);
    }

    @Test
    void axesDependOnlyOnTheInstant() {
        UniverseClock steps = new UniverseClock();
        for (int tick = 0; tick < 200; tick++) {
            steps.advance(UniverseClock.NORMAL_TICK_MICROS);
            CATALOG.axes(EARTH, steps.micros());
        }
        UniverseClock jump = new UniverseClock();
        jump.advance(200 * UniverseClock.NORMAL_TICK_MICROS);
        BodyCatalog fresh = new BodyCatalog();
        for (Body body : CATALOG.bodies()) {
            assertEquals(CATALOG.axes(body.id(), steps.micros()),
                    fresh.axes(body.id(), jump.micros()));
        }
    }

    private static void assertDirection(Vector3 expected, Vector3 actual) {
        assertEquals(0, Math.atan2(expected.cross(actual).norm(), expected.dot(actual)), 1e-9);
    }
}
