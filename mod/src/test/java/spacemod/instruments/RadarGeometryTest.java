package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;

class RadarGeometryTest {
    private static final Vector3 STILL = Vector3.ZERO;

    private static RelativeDirection seen(double x, double y, double z, Quat attitude) {
        return RelativeDirection.of(new Vector3(x, y, z), STILL, attitude);
    }

    private static void angles(RelativeDirection to, double bearing, double right, double elevation,
            double offNose) {
        assertEquals(bearing, to.bearing(), 1e-6);
        assertEquals(right, Math.signum(Math.round(to.right() * 1e9)));
        assertEquals(elevation, to.elevation(), 1e-6);
        assertEquals(offNose, to.offNose(), 1e-6);
    }

    @Test
    void directionsForKnownAttitudes() {
        // Level: the nose is +z, up +y and, the craft facing south, its right -x.
        angles(seen(0, 0, 10, Quat.IDENTITY), 0, 0, 0, 0);
        angles(seen(-10, 0, 0, Quat.IDENTITY), 90, 1, 0, 90);
        angles(seen(10, 0, 10, Quat.IDENTITY), 45, -1, 0, 45);
        angles(seen(0, -10, -10, Quat.IDENTITY), 180, 0, -45, 135);
        // Turned to face west (yaw 90): what was ahead is on the left.
        angles(seen(0, 0, 10, Quat.ofYaw(90)), 90, -1, 0, 90);
        angles(seen(-10, 0, 0, Quat.ofYaw(90)), 0, 0, 0, 0);
        // Nose up 30 degrees: a turn about the craft's left axis, backwards.
        angles(seen(0, 0, 10, Quat.about(new Vec(1, 0, 0), Math.toRadians(-30))), 0, 0, -30, 30);
        // Rolled right side down: what is overhead is to the left.
        angles(seen(0, 10, 0, Quat.about(new Vec(0, 0, 1), Math.toRadians(90))), 90, -1, 0, 90);
        assertEquals("--", seen(0, 10, 0, Quat.IDENTITY).bearingText());
        assertEquals("90° UP", seen(0, 10, 0, Quat.IDENTITY).elevationText());
        assertEquals("45° L", seen(10, 0, 10, Quat.IDENTITY).bearingText());
        assertEquals(5, RelativeDirection.of(new Vector3(1, 0, 0), new Vector3(3, 4, 0), Quat.IDENTITY)
                .relativeSpeed(), 1e-12);
    }

    @Test
    void contactsGoWhereTheirDirectionSaysFartherTheFartherTheyAre() {
        for (double range : new double[] {100, 300, 1000, 3000, 10_000, 30_000, 100_000, RadarGeometry.ALL}) {
            double full = range == RadarGeometry.ALL ? 1e8 : range;
            var ahead = RadarGeometry.place(seen(0, 0, full / 2, Quat.IDENTITY), range);
            var behind = RadarGeometry.place(seen(0, 0, -full / 2, Quat.IDENTITY), range);
            var right = RadarGeometry.place(seen(-full / 2, 0, 0, Quat.IDENTITY), range);
            assertTrue(ahead.at().y() < RadarGeometry.CENTRE_Y && behind.at().y() > RadarGeometry.CENTRE_Y);
            assertTrue(right.at().x() > RadarGeometry.CENTRE_X);
            assertEquals(RadarGeometry.CENTRE_X, ahead.at().x(), 1e-9);
            var above = RadarGeometry.place(seen(0, full / 4, full / 4, Quat.IDENTITY), range);
            var below = RadarGeometry.place(seen(0, -full / 4, full / 4, Quat.IDENTITY), range);
            assertTrue(above.above() && above.at().y() < above.foot().y());
            assertFalse(below.above());
            assertTrue(below.at().y() > below.foot().y());
            assertFalse(ahead.beyond());
            var far = RadarGeometry.place(seen(0, 0, full * 3, Quat.IDENTITY), range);
            assertTrue(far.beyond());
            assertEquals(1, RadarGeometry.radius(full * 3, range), 1e-12);
            double nearer = RadarGeometry.radius(full / 100, range);
            assertTrue(nearer >= RadarGeometry.CLEAR && nearer < RadarGeometry.radius(full / 2, range));
        }
        assertEquals(RadarGeometry.CLEAR + (1 - RadarGeometry.CLEAR) * 3 / 7,
                RadarGeometry.radius(10_000, RadarGeometry.ALL), 1e-12);
    }

    @Test
    void rangesStepAndAreWritten() {
        assertEquals(300, RadarGeometry.step(100, 1));
        assertEquals(100, RadarGeometry.step(100, -1));
        assertEquals(RadarGeometry.ALL, RadarGeometry.step(100_000, 1));
        assertEquals(100_000, RadarGeometry.step(RadarGeometry.ALL, -1));
        assertEquals("10 km · linear", RadarGeometry.scale(10_000));
        assertEquals("1.5 km", RadarGeometry.length(1500));
        assertEquals("1,000 km", RadarGeometry.length(1_000_000));
    }

    @Test
    void contactsAtOnePlaceStayFindable() {
        var near = new RadarGeometry.Point(50, 50, 0);
        var also = new RadarGeometry.Point(52, 51, 0);
        var far = new RadarGeometry.Point(90, 50, 0);
        var clusters = RadarGeometry.cluster(List.of("a", "b", "c"),
                name -> name.equals("a") ? near : name.equals("b") ? also : far);
        assertEquals(List.of(List.of("a", "b"), List.of("c")), clusters);
        assertEquals("a", RadarGeometry.next(clusters.getFirst(), "c"));
        assertEquals("b", RadarGeometry.next(clusters.getFirst(), "a"));
        assertEquals("a", RadarGeometry.next(clusters.getFirst(), "b"));
    }
}
