package world01.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.BodyAxes;
import spacemod.frames.NativeAxes;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Expected values here come from other formulas than the code's: latitude and longitude, and differences in time. */
class MappingTest {
    private static final long T = 123_456_789_000L;

    private static SurfaceState craft(double x, double height, double z, double vx, double vy, double vz, Quat q) {
        return new SurfaceState(new Vector3(x, height + Site.SEA_LEVEL, z), new Vector3(vx, vy, vz), q);
    }

    private static void near(Vector3 expected, Vector3 actual, double tolerance) {
        assertTrue(expected.minus(actual).norm() <= tolerance, expected + " but " + actual);
    }

    private static Quat random(Random random) {
        return new Quat(random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian())
                .normalized();
    }

    @Test
    void upThenDownGivesTheStartBack() {
        Random random = new Random(1);
        for (int i = 0; i < 2000; i++) {
            double x = random.nextDouble(-1e5, 1e5);
            double z = random.nextDouble(-1e5, 1e5);
            double height = random.nextDouble(400, 5000);
            List<SurfaceState> group = List.of(
                    craft(x, height, z, 100, 200, -50, random(random)),
                    craft(x + 20, height - 5, z + 22, 101, 198, -51, random(random)));
            long t = random.nextLong(1L << 50);
            Mapping.Down back = Mapping.down(Mapping.up(group, t), t, x + 10, z + 11);
            near(new Vector3(x + 10, height - 2.5, z + 11), back.below(), 1e-6);
            for (int k = 0; k < 2; k++) {
                near(group.get(k).position(), back.craft().get(k).position(), 1e-6);
                near(group.get(k).velocity(), back.craft().get(k).velocity(), 1e-9);
                assertTrue(group.get(k).rotation().angleTo(back.craft().get(k).rotation()) < 1e-9);
            }
        }
    }

    /** The place by spherical trigonometry in 40 digits, from latitude, longitude and bearing. */
    @Test
    void theSiteAndPlacesNearItAreWhereTheyShouldBe() {
        BodyAxes axes = Bodies.CATALOG.axes(BodyCatalog.EARTH, T);
        for (double[] at : new double[][] {{0, 0}, {5000, 0}, {0, -5000}, {60_000, 80_000}, {-3, 4}}) {
            double angle = Math.hypot(at[0], at[1]) / Site.RADIUS;
            double bearing = Math.atan2(at[0], -at[1]); // from north towards east
            double latitude = Math.asin(Math.sin(Site.LATITUDE) * Math.cos(angle)
                    + Math.cos(Site.LATITUDE) * Math.sin(angle) * Math.cos(bearing));
            double longitude = Math.atan2(Math.sin(bearing) * Math.sin(angle) * Math.cos(Site.LATITUDE),
                    Math.cos(angle) - Math.sin(Site.LATITUDE) * Math.sin(latitude));
            Vector3 expected = axes.primeMeridian().scale(Math.cos(latitude) * Math.cos(longitude))
                    .plus(axes.east().scale(Math.cos(latitude) * Math.sin(longitude)))
                    .plus(axes.pole().scale(Math.sin(latitude))).scale(Site.RADIUS + 3000);
            Vector3 actual = Mapping.up(List.of(craft(at[0], 3000, at[1], 0, 0, 0, Quat.IDENTITY)), T)
                    .getFirst().state().state().position();
            near(expected, actual, 1e-6);
        }
    }

    /** Difference in time of where the same block is, which knows nothing of the formula for the ground's motion. */
    @Test
    void aCraftAtRestMovesWithTheGround() {
        SurfaceState still = craft(700, 3000, -400, 0, 0, 0, Quat.IDENTITY);
        StateVector state = Mapping.up(List.of(still), T).getFirst().state().state();
        Vector3 before = Mapping.up(List.of(still), T - 1_000_000).getFirst().state().state().position();
        Vector3 after = Mapping.up(List.of(still), T + 1_000_000).getFirst().state().state().position();
        near(after.minus(before).scale(0.5), state.velocity(), 1e-6);
        // 2π(R + h) cos φ over a sidereal day.
        double expected = 2 * Math.PI * (Site.RADIUS + 3000) * Math.cos(Site.LATITUDE) / 86164.0905;
        assertEquals(expected, state.velocity().norm(), 0.02);
        assertEquals(434, state.velocity().norm(), 1);
    }

    /** Also a moving craft, by the same difference: its velocity over the ground is carried over whole. */
    @Test
    void aMovingCraftKeepsItsVelocityRelativeToTheGround() {
        for (double[] v : new double[][] {{0, 250, 0}, {150, 200, 0}, {0, 0, 250}, {-90, -120, 200}}) {
            SurfaceState now = craft(30, 3000, 20, v[0], v[1], v[2], Quat.IDENTITY);
            double dt = 0.01;
            SurfaceState then = craft(30 + v[0] * dt, 3000 + v[1] * dt, 20 + v[2] * dt, 0, 0, 0, Quat.IDENTITY);
            SurfaceState earlier = craft(30 - v[0] * dt, 3000 - v[1] * dt, 20 - v[2] * dt, 0, 0, 0, Quat.IDENTITY);
            Vector3 difference = Mapping.up(List.of(then), T + 10_000).getFirst().state().state().position()
                    .minus(Mapping.up(List.of(earlier), T - 10_000).getFirst().state().state().position())
                    .scale(1 / (2 * dt));
            // Blocks are metres at sea level, so 3 km up the same blocks are 1.00047 m: within 0.12 m/s.
            near(difference, Mapping.up(List.of(now), T).getFirst().state().state().velocity(), 0.13);
        }
    }

    @Test
    void heightSpeedTiltAndDistancesAreKeptFarFromTheSite() {
        Random random = new Random(2);
        for (double far : new double[] {0, 100, 10_000, 100_000}) {
            Quat[] tilt = {random(random), random(random)};
            List<SurfaceState> group = List.of(craft(far, 2990, -far, 150, 200, 0, tilt[0]),
                    craft(far + 10, 2990, -far + 28.284271247461902, 150, 200, 0, tilt[1]));
            List<SpaceState> up = Mapping.up(group, T);
            Vector3[] r = {up.get(0).state().state().position(), up.get(1).state().state().position()};
            assertEquals(30, r[0].minus(r[1]).norm(), 1e-6);
            // √(x² + y² + z²) in 40 digits.
            BigDecimal square = BigDecimal.ZERO;
            Vector3 middle = r[0].plus(r[1]).scale(0.5);
            for (double c : new double[] {middle.x(), middle.y(), middle.z()}) {
                square = square.add(new BigDecimal(c).pow(2));
            }
            double radius = square.sqrt(new MathContext(40)).doubleValue();
            assertEquals(2990, radius - Site.RADIUS, 1e-6);
            Vector3 vertical = middle.scale(1 / radius);
            BodyAxes axes = Bodies.CATALOG.axes(BodyCatalog.EARTH, T);
            for (int i = 0; i < 2; i++) {
                Vector3 overGround = up.get(i).state().state().velocity()
                        .minus(axes.pole().cross(r[i]).scale(2 * Math.PI * 1.00273781191135448 / 86400));
                assertEquals(250, overGround.norm(), 1e-6);
                assertEquals(200, overGround.dot(vertical), 1e-6);
                // The craft's own up and nose against the vertical, on both sides.
                for (Vec own : new Vec[] {new Vec(0, 1, 0), new Vec(0, 0, 1)}) {
                    Vec there = up.get(i).rotation().apply(own);
                    double cos = NativeAxes.toAstro(new Vector3(there.x(), there.y(), there.z())).dot(vertical);
                    assertEquals(tilt[i].apply(own).y(), cos, 1e-9);
                }
            }
        }
    }

    /** Turns of the craft's axes seen from the other craft: the pair is moved as one rigid thing. */
    @Test
    void theOtherCraftIsSeenInTheSamePlace() {
        Quat q = Quat.about(new Vec(0.6, 0, 0.8), 0.4);
        List<SurfaceState> group = List.of(craft(0, 3000, 0, 0, 250, 0, q),
                craft(10, 3003, 28, 0, 250, 0, Quat.IDENTITY));
        List<SpaceState> up = Mapping.up(group, T);
        Vector3 to = NativeAxes.toNative(up.get(1).state().state().position()
                .minus(up.get(0).state().state().position()));
        Vec before = q.conjugate().apply(new Vec(10, 3, 28));
        Vec after = up.get(0).rotation().conjugate().apply(new Vec(to.x(), to.y(), to.z()));
        assertTrue(before.sub(after).length() < 1e-6, before + " but " + after);
    }

    @Test
    void laterCraftWithTheSameTargetKeepTheirDistance() {
        Landing landing = new Landing(5000, 700, 100, 200);
        Vector3 block = landing.block(new Vector3(5030, 2400, 690));
        assertEquals(130, block.x());
        assertEquals(190, block.z());
    }
}
