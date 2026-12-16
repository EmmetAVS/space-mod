package spacemod.frames;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class ShipAndRegionFrameTest {

    private static final double H = Math.sqrt(0.5);
    private static final double V = 7546.053290107542;

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private static AstroState astro(String body, long t, Vector3 r, Vector3 vel) {
        return new AstroState(body, t, new StateVector(r, vel));
    }

    private static final RegionFrame REGION =
            new RegionFrame(v(10000, 128, 0), astro("e", 5, v(7e6, 0, 0), v(0, V, 0)));
    private static final ShipFrame SHIP = new ShipFrame(
            astro("e", 5, v(7000100, 50, 20), v(0, V + 2, -1)),
            new Rotation(H, H, 0, 0), v(0, 0, 0.1), v(0.5, 0.5, 0.5));
    private static final ShipState SEAT = new ShipState(v(0.5, 0.5, 2.5), Vector3.ZERO);

    private static void assertClose(Vector3 expected, Vector3 actual, double tolerance) {
        assertEquals(0, expected.minus(actual).norm(), tolerance,
                () -> "expected " + expected + ", got " + actual);
    }

    @Test
    void regionExampleAndRecentring() {
        NativeState state = REGION.toNative(SHIP.craft());
        assertClose(v(10100, 148, -50), state.position(), 1e-6);
        assertClose(v(0, -1, -2), state.velocity(), 1e-9);
        AstroState back = REGION.toAstro(state);
        assertClose(SHIP.craft().state().position(), back.state().position(), 1e-6);
        assertClose(SHIP.craft().state().velocity(), back.state().velocity(), 1e-9);

        RegionFrame recentred =
                new RegionFrame(REGION.anchor(), astro("e", 5, v(7e6, 100, 0), v(0, V, 0)));
        NativeState moved = REGION.toRegion(recentred, state);
        assertClose(v(10100, 148, 50), moved.position(), 1e-6);
        assertClose(state.velocity(), moved.velocity(), 1e-9);
    }

    @Test
    void shipExample() {
        AstroState point = SHIP.toAstro(SEAT);
        assertClose(v(7000100, 48, 20), point.state().position(), 1e-6);
        assertClose(v(0.2, V + 2, -1), point.state().velocity(), 1e-9);
        ShipState back = SHIP.toShip(point);
        assertClose(SEAT.position(), back.position(), 1e-6);
        assertClose(SEAT.velocity(), back.velocity(), 1e-9);

        NativeState inRegion = REGION.toNative(SHIP, SEAT);
        assertClose(v(10100, 148, -48), inRegion.position(), 1e-6);
        assertClose(v(0.2, -1, -2), inRegion.velocity(), 1e-9);
        ShipState again = REGION.toShip(SHIP, inRegion);
        assertClose(SEAT.position(), again.position(), 1e-6);
        assertClose(SEAT.velocity(), again.velocity(), 1e-9);
    }

    @Test
    void movingTheReferencePointMovesNoPoint() {
        ShipFrame other = SHIP.withReferencePoint(v(4.5, -2.5, 1.5));
        assertEquals(v(4.5, -2.5, 1.5), other.referencePoint());
        assertClose(SHIP.toAstro(SEAT).state().position(),
                other.toAstro(SEAT).state().position(), 1e-8);
        assertClose(SHIP.toAstro(SEAT).state().velocity(),
                other.toAstro(SEAT).state().velocity(), 1e-8);
    }

    /** The regression test for the grouping of terms: a route through astro coordinates fails. */
    @Test
    void seatFarFromTheSunKeepsBlockScalePrecision() {
        Vector3 rO = v(1.0312345678e11, -1.0837654321e11, 3.21e7);
        RegionFrame region = new RegionFrame(v(1234.5, 128, -4321.25),
                astro("s", 0, rO, v(21000.123, 20500.456, 3.5)));
        ShipFrame ship = new ShipFrame(
                astro("s", 0, rO.plus(v(312.7, -455.1, 99.9)), v(21003.3, 20497.7, 4.25)),
                new Rotation(0.5, -0.5, 0.5, 0.5), v(0.3, -0.5, 0.7), v(3.25, 7.5, -2.125));
        ShipState seat = new ShipState(v(20.1, -31.3, 44.7), v(1.1, 2.2, -3.3));
        ShipState back = region.toShip(ship, region.toNative(ship, seat));
        assertClose(seat.position(), back.position(), 1e-9);
        assertClose(seat.velocity(), back.velocity(), 1e-9);
    }

    @Test
    void mismatchesAreRejected() {
        AstroState wrongBody = astro("m", 5, Vector3.ZERO, Vector3.ZERO);
        AstroState wrongTime = astro("e", 6, Vector3.ZERO, Vector3.ZERO);
        NativeState any = new NativeState(Vector3.ZERO, Vector3.ZERO);
        for (AstroState wrong : new AstroState[] {wrongBody, wrongTime}) {
            ShipFrame wrongShip = new ShipFrame(wrong, Rotation.IDENTITY, Vector3.ZERO, Vector3.ZERO);
            assertThrows(IllegalArgumentException.class, () -> SHIP.toShip(wrong));
            assertThrows(IllegalArgumentException.class, () -> REGION.toNative(wrong));
            assertThrows(IllegalArgumentException.class, () -> REGION.toNative(wrongShip, SEAT));
            assertThrows(IllegalArgumentException.class, () -> REGION.toShip(wrongShip, any));
            assertThrows(IllegalArgumentException.class,
                    () -> REGION.toRegion(new RegionFrame(Vector3.ZERO, wrong), any));
        }
    }

    @Test
    void nulls() {
        Vector3 z = Vector3.ZERO;
        AstroState craft = SHIP.craft();
        Rotation q = Rotation.IDENTITY;
        assertThrows(NullPointerException.class, () -> new AstroState(null, 0, craft.state()));
        assertThrows(NullPointerException.class, () -> new AstroState("e", 0, null));
        assertThrows(NullPointerException.class, () -> new FixedState(null, z));
        assertThrows(NullPointerException.class, () -> new NativeState(z, null));
        assertThrows(NullPointerException.class, () -> new ShipState(null, z));
        assertThrows(NullPointerException.class, () -> new ShipFrame(null, q, z, z));
        assertThrows(NullPointerException.class, () -> new ShipFrame(craft, null, z, z));
        assertThrows(NullPointerException.class, () -> new ShipFrame(craft, q, null, z));
        assertThrows(NullPointerException.class, () -> new ShipFrame(craft, q, z, null));
        assertThrows(NullPointerException.class, () -> new RegionFrame(null, craft));
        assertThrows(NullPointerException.class, () -> new RegionFrame(z, null));
        assertThrows(NullPointerException.class, () -> SHIP.toAstro(null));
        assertThrows(NullPointerException.class, () -> SHIP.toShip(null));
        assertThrows(NullPointerException.class, () -> SHIP.withReferencePoint(null));
        assertThrows(NullPointerException.class, () -> REGION.toNative((AstroState) null));
        assertThrows(NullPointerException.class, () -> REGION.toAstro(null));
        assertThrows(NullPointerException.class, () -> REGION.toRegion(null, null));
        assertThrows(NullPointerException.class, () -> REGION.toNative(null, SEAT));
        assertThrows(NullPointerException.class, () -> REGION.toNative(SHIP, null));
        assertThrows(NullPointerException.class, () -> REGION.toShip(null, null));
        assertThrows(NullPointerException.class, () -> REGION.toShip(SHIP, null));
    }

    @Test
    void nonFiniteInputs() {
        Vector3 z = Vector3.ZERO;
        AstroState craft = SHIP.craft();
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY}) {
            Vector3 b = v(0, bad, 0);
            assertThrows(IllegalArgumentException.class, () -> astro("e", 0, b, z));
            assertThrows(IllegalArgumentException.class, () -> astro("e", 0, z, b));
            assertThrows(IllegalArgumentException.class, () -> new FixedState(b, z));
            assertThrows(IllegalArgumentException.class, () -> new FixedState(z, b));
            assertThrows(IllegalArgumentException.class, () -> new NativeState(b, z));
            assertThrows(IllegalArgumentException.class, () -> new NativeState(z, b));
            assertThrows(IllegalArgumentException.class, () -> new ShipState(b, z));
            assertThrows(IllegalArgumentException.class, () -> new ShipState(z, b));
            assertThrows(IllegalArgumentException.class,
                    () -> new ShipFrame(craft, Rotation.IDENTITY, b, z));
            assertThrows(IllegalArgumentException.class,
                    () -> new ShipFrame(craft, Rotation.IDENTITY, z, b));
            assertThrows(IllegalArgumentException.class, () -> new RegionFrame(b, craft));
            assertThrows(IllegalArgumentException.class, () -> SHIP.withReferencePoint(b));
        }
    }

    @Test
    void nonFiniteResultsThrowArithmeticException() {
        double max = Double.MAX_VALUE;
        Vector3 big = v(max, max, max);
        Vector3 negative = v(-max, -max, -max);
        AstroState huge = astro("e", 5, big, big);
        AstroState opposite = astro("e", 5, negative, negative);
        RegionFrame region = new RegionFrame(big, opposite);
        ShipFrame ship = new ShipFrame(huge, Rotation.IDENTITY, Vector3.ZERO, negative);
        assertThrows(ArithmeticException.class, () -> ship.toAstro(new ShipState(big, big)));
        assertThrows(ArithmeticException.class, () -> ship.toShip(opposite));
        assertThrows(ArithmeticException.class, () -> ship.withReferencePoint(big));
        assertThrows(ArithmeticException.class, () -> region.toNative(huge));
        assertThrows(ArithmeticException.class, () -> region.toAstro(new NativeState(negative, big)));
        assertThrows(ArithmeticException.class, () -> region.toRegion(
                new RegionFrame(big, huge), new NativeState(negative, big)));
        assertThrows(ArithmeticException.class,
                () -> region.toNative(ship, new ShipState(big, big)));
        assertThrows(ArithmeticException.class,
                () -> region.toShip(ship, new NativeState(negative, big)));
    }
}
