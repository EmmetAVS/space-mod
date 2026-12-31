package body03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.frames.BodyAxes;
import spacemod.orbit.Vector3;

/** Acceptance criterion 2: R3, with BODY-02 R2's accuracy. */
class RotationTest {
    private static final MathContext MC = new MathContext(50);
    private static final BigDecimal TWO_PI = new BigDecimal("6.283185307179586476925286766559005768394338798750");

    private static BigDecimal rate() {
        BigDecimal a = BigDecimal.valueOf(384_400_000L);
        return new BigDecimal(B.MU_EARTH + B.MU_MOON).divide(a.pow(3), MC).sqrt(MC);
    }

    private static double angle(Vector3 a, Vector3 b) {
        return Math.atan2(a.cross(b).norm(), a.dot(b));
    }

    /** R1's starting direction turned by the rate of R3. */
    private static Vector3 prime(long t) {
        double start = Math.toRadians((125.08 + 318.15 + 135.27 + 180) % 360);
        double turned = rate().multiply(BigDecimal.valueOf(t).movePointLeft(6)).remainder(TWO_PI, MC).doubleValue();
        return B.v(Math.cos(start + turned), Math.sin(start + turned), 0);
    }

    @Test
    void theMoonSpinsAtTheOrbitRate() {
        Random g = B.rng("spin");
        for (int i = 0; i < 20_000; i++) {
            long t = i == 0 ? 0 : i < 3 ? (i == 1 ? 1 : -1) * 1_000_000_000_000_000L
                : B.logMicros(g, 1, 1e15) * (i % 4 == 0 ? -1 : 1);
            BodyAxes axes = B.CATALOG.axes(B.MOON, t);
            Vector3 want = prime(t);
            assertTrue(angle(axes.primeMeridian(), want) <= 1e-9, "t=" + t + " " + angle(axes.primeMeridian(), want));
            assertTrue(angle(axes.pole(), B.v(0, 0, 1)) <= 1e-9);
            assertTrue(angle(axes.east(), B.v(0, 0, 1).cross(want)) <= 1e-9, "east at t=" + t);
        }
    }

    @Test
    void theMoonTurnsFullyInOnePeriod() {
        BigDecimal period = TWO_PI.divide(rate(), MC);
        assertEquals(2_357_389.941, period.doubleValue(), 5e-4);
        long micros = period.movePointRight(6).setScale(0, java.math.RoundingMode.HALF_EVEN).longValueExact();
        BodyAxes start = B.CATALOG.axes(B.MOON, 0);
        BodyAxes end = B.CATALOG.axes(B.MOON, micros);
        assertTrue(angle(start.primeMeridian(), end.primeMeridian()) <= 1e-9);
        assertTrue(angle(start.east(), end.east()) <= 1e-9);
        assertTrue(angle(start.pole(), end.pole()) <= 1e-9);
    }

    @Test
    void theNearSideFacesTheEarth() {
        long period = 2_357_389_941_000L;
        for (long from : new long[] {0, 10 * B.YEAR, 100 * B.YEAR}) {
            double lonLow = 0;
            double lonHigh = 0;
            double latLow = 0;
            double latHigh = 0;
            for (int i = 0; i <= 60_000; i++) {
                long t = from + 3 * period / 60_000 * i;
                BodyAxes axes = B.CATALOG.axes(B.MOON, t);
                Vector3 p = B.CATALOG.state(B.MOON, t).position();
                Vector3 d = p.scale(-1 / p.norm());
                double lon = Math.toDegrees(Math.atan2(d.dot(axes.east()), d.dot(axes.primeMeridian())));
                double lat = Math.toDegrees(Math.asin(d.dot(axes.pole())));
                assertTrue(Math.abs(lon) <= 6.5, "longitude " + lon + " at " + t);
                assertTrue(Math.abs(lat) <= 5.2, "latitude " + lat + " at " + t);
                assertTrue(Math.toDegrees(angle(d, axes.primeMeridian())) <= 8, "axis at " + t);
                lonLow = Math.min(lonLow, lon);
                lonHigh = Math.max(lonHigh, lon);
                latLow = Math.min(latLow, lat);
                latHigh = Math.max(latHigh, lat);
            }
            assertTrue(lonLow < 0 && lonHigh > 0 && latLow < 0 && latHigh > 0, "libration has both signs");
        }
    }
}
