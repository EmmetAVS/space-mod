package core03;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFixedFrame;
import spacemod.frames.FixedState;
import spacemod.frames.NativeAxes;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.frames.Rotation;
import spacemod.frames.ShipFrame;
import spacemod.frames.ShipState;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseTime;

/** Acceptance criterion 1: every numeric example under "Worked examples" in CORE-02. */
class WorkedExamplesTest {
    private static final double POS = 1e-6;
    private static final double VEL = 1e-9;
    private static final String EARTH = "spacemod:earth";

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private static void near(Vector3 expected, Vector3 observed, double tolerance) {
        double error = observed.minus(expected).norm();
        if (!(error <= tolerance)) {
            throw new AssertionError("expected " + expected + " observed " + observed
                    + " error " + error + " tolerance " + tolerance);
        }
    }

    private final Vector3 ro = v(7000000, 0, 0);
    private final Vector3 vo = v(0, 7546.053290107542, 0);
    private final Vector3 anchor = v(10000, 128, 0);
    private final RegionFrame region = new RegionFrame(anchor, Gen.astro(EARTH, 0, ro, vo));
    private final AstroState craft = Gen.astro(EARTH, 0, v(7000100, 50, 20), v(0, 7548.053290107542, -1));
    private final ShipFrame ship = new ShipFrame(craft, new Rotation(Math.sqrt(0.5), Math.sqrt(0.5), 0, 0),
            v(0, 0, 0.1), v(0.5, 0.5, 0.5));
    private final ShipState point = new ShipState(v(0.5, 0.5, 2.5), Vector3.ZERO);

    @Test
    void regionToNative() {
        NativeState n = region.toNative(craft);
        near(v(10100, 148, -50), n.position(), POS);
        near(v(0, -1, -2), n.velocity(), VEL);
        near(v(0, -0.05, -0.1), n.velocity().scale(1.0 / 20), VEL);
    }

    @Test
    void regionToAstro() {
        AstroState a = region.toAstro(new NativeState(v(10100, 148, -50), v(0, -1, -2)));
        assertEquals(EARTH, a.body());
        assertEquals(0, a.t());
        near(craft.state().position(), a.state().position(), POS);
        near(craft.state().velocity(), a.state().velocity(), VEL);
    }

    @Test
    void recentring() {
        RegionFrame moved = new RegionFrame(anchor, Gen.astro(EARTH, 0, ro.plus(v(0, 100, 0)), vo));
        NativeState n = region.toRegion(moved, new NativeState(v(10100, 148, -50), v(0, -1, -2)));
        near(v(10100, 148, 50), n.position(), POS);
        near(v(0, -1, -2), n.velocity(), VEL);
    }

    @Test
    void shipToAstro() {
        AstroState a = ship.toAstro(point);
        near(v(7000100, 48, 20), a.state().position(), POS);
        near(v(0.2, 7548.053290107542, -1), a.state().velocity(), VEL);
    }

    @Test
    void shipOffsetRotates() {
        near(v(0, -2, 0), ship.attitude().apply(v(0, 0, 2)), POS);
    }

    @Test
    void astroToShip() {
        ShipState s = ship.toShip(Gen.astro(EARTH, 0, v(7000100, 48, 20), v(0.2, 7548.053290107542, -1)));
        near(point.position(), s.position(), POS);
        near(Vector3.ZERO, s.velocity(), VEL);
    }

    @Test
    void shipToRegion() {
        NativeState n = region.toNative(ship, point);
        near(v(10100, 148, -48), n.position(), POS);
        near(v(0.2, -1, -2), n.velocity(), VEL);
    }

    @Test
    void regionToShip() {
        ShipState s = region.toShip(ship, new NativeState(v(10100, 148, -48), v(0.2, -1, -2)));
        near(point.position(), s.position(), POS);
        near(Vector3.ZERO, s.velocity(), VEL);
    }

    @Test
    void craftAssembledInSpaceStartsAtMTranspose() {
        Rotation q = NativeAxes.toAstro(Rotation.IDENTITY);
        near(v(1, 0, 0), q.apply(v(1, 0, 0)), 1e-12);
        near(v(0, 0, 1), q.apply(v(0, 1, 0)), 1e-12);
        near(v(0, -1, 0), q.apply(v(0, 0, 1)), 1e-12);
    }

    private final BodyFixedFrame fixed = new BodyFixedFrame(EARTH, v(0, 0, 1), v(1, 0, 0), 7.2921150e-5, Math.PI / 2);

    @Test
    void bodyFixedToFixed() {
        FixedState f = fixed.toFixed(Gen.astro(EARTH, 0, ro, vo));
        near(v(0, -7000000, 0), f.position(), POS);
        near(v(7035.605240107542, 0, 0), f.velocity(), VEL);
    }

    @Test
    void bodyFixedToInertial() {
        AstroState a = fixed.toInertial(new FixedState(v(0, -7000000, 0), v(7035.605240107542, 0, 0)), 0);
        assertEquals(EARTH, a.body());
        assertEquals(0, a.t());
        near(ro, a.state().position(), POS);
        near(vo, a.state().velocity(), VEL);
    }

    @Test
    void firstTick() {
        assertEquals(50_000L, UniverseTime.plusSeconds(0, 0.05));
        assertEquals(0.05, UniverseTime.secondsBetween(0, 50_000));
    }

    @Test
    void thirtyDays() {
        assertEquals(2_592_000_000_000L, UniverseTime.plusSeconds(0, 30 * 86_400.0));
        assertEquals(2_592_000.0, UniverseTime.secondsBetween(0, 2_592_000_000_000L));
    }
}
