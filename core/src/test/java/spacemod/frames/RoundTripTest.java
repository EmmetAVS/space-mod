package spacemod.frames;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The six round trips of the CORE-03 acceptance criteria, at their stated tolerances. */
class RoundTripTest {

    private static final int CASES = 20_000;
    private static final double AU = 1.496e11;

    private final Random random = new Random(7);

    private Vector3 direction() {
        Vector3 v = new Vector3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
        return v.scale(1 / v.norm());
    }

    private Vector3 within(double radius) {
        return direction().scale(radius * random.nextDouble());
    }

    private Rotation rotation() {
        double w = random.nextGaussian();
        double x = random.nextGaussian();
        double y = random.nextGaussian();
        double z = random.nextGaussian();
        double n = Math.sqrt(w * w + x * x + y * y + z * z);
        return new Rotation(w / n, x / n, y / n, z / n);
    }

    private static AstroState astro(Vector3 r, Vector3 v) {
        return new AstroState("b", 0, new StateVector(r, v));
    }

    private static void assertSame(Vector3 r, Vector3 v, Vector3 r2, Vector3 v2,
                                   double position, double velocity) {
        assertEquals(0, r.minus(r2).norm(), position);
        assertEquals(0, v.minus(v2).norm(), velocity);
    }

    @Test
    void shipNativeShip() {
        for (int n = 0; n < CASES; n++) {
            Vector3 rO = direction().scale(AU);
            Vector3 vO = within(3.1e4);
            RegionFrame region = new RegionFrame(within(2e4), astro(rO, vO));
            Vector3 ref = within(50);
            ShipFrame ship = new ShipFrame(astro(rO.plus(within(999)), vO.plus(within(9.9))),
                    rotation(), within(1), ref);
            ShipState start = new ShipState(ref.plus(within(100)), within(10));
            ShipState end = region.toShip(ship, region.toNative(ship, start));
            assertSame(start.position(), start.velocity(), end.position(), end.velocity(),
                    1e-9, 1e-9);
        }
    }

    private void nativeAstroNative(double originDistance, double positionTolerance) {
        for (int n = 0; n < CASES; n++) {
            Vector3 anchor = within(2e4);
            RegionFrame region = new RegionFrame(anchor,
                    astro(direction().scale(originDistance), within(3.1e4)));
            NativeState start = new NativeState(anchor.plus(within(999)), within(100));
            NativeState end = region.toNative(region.toAstro(start));
            assertSame(start.position(), start.velocity(), end.position(), end.velocity(),
                    positionTolerance, 1e-9);
        }
    }

    @Test
    void nativeAstroNativeNearEarth() {
        nativeAstroNative(7e6, 2e-8);
    }

    @Test
    void nativeAstroNativeFarFromSun() {
        nativeAstroNative(AU, 1e-4);
    }

    @Test
    void shipAstroShip() {
        for (int n = 0; n < CASES; n++) {
            Vector3 ref = within(50);
            ShipFrame ship = new ShipFrame(astro(direction().scale(AU), within(3.1e4)),
                    rotation(), within(1), ref);
            ShipState start = new ShipState(ref.plus(within(100)), within(10));
            ShipState end = ship.toShip(ship.toAstro(start));
            assertSame(start.position(), start.velocity(), end.position(), end.velocity(),
                    1e-4, 2e-4);
        }
    }

    @Test
    void inertialFixedInertial() {
        long century = 100L * 365 * 86_400 * 1_000_000;
        for (int n = 0; n < CASES; n++) {
            Vector3 axis = direction();
            Vector3 perpendicular = axis.cross(direction());
            BodyFixedFrame frame = new BodyFixedFrame("b", axis,
                    perpendicular.scale(1 / perpendicular.norm()), 7.2921150e-5,
                    random.nextDouble() * 6);
            AstroState start = new AstroState("b", random.nextLong(-century, century),
                    new StateVector(direction().scale(6.4e6), within(1e4)));
            AstroState end = frame.toInertial(frame.toFixed(start), start.t());
            assertSame(start.state().position(), start.state().velocity(),
                    end.state().position(), end.state().velocity(), 1e-6, 1e-8);
        }
    }

    @Test
    void earthSunEarth() {
        BodyTree tree = BodyTree.of(new BodyCatalog());
        for (int n = 0; n < 2000; n++) {
            AstroState start = new AstroState(BodyCatalog.EARTH,
                    random.nextLong(-2_592_000_000_000L, 2_592_000_000_000L),
                    new StateVector(direction().scale(7e6), within(1e4)));
            AstroState end = BodyFrames.convert(tree,
                    BodyFrames.convert(tree, start, BodyCatalog.SUN), BodyCatalog.EARTH);
            assertSame(start.state().position(), start.state().velocity(),
                    end.state().position(), end.state().velocity(), 1e-4, 1e-9);
        }
    }
}
