package world01.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Quat;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class AscentTest {
    private static final long T = 70_000_000_000L;

    private static AstroState state(Ascent.At at, double along, long t) {
        return Mapping.up(List.of(new SurfaceState(new Vector3(0, at.height() + Site.SEA_LEVEL, 0),
                new Vector3(along, at.climb(), 0), Quat.IDENTITY)), t).getFirst().state();
    }

    @Test
    void itRisesWithoutAJumpAndArrivesInTime() {
        Ascent.At before = Ascent.at(3000, 550, 0);
        assertEquals(3000, before.height());
        for (double s = 0.05; !before.arrived(); s += 0.05) {
            Ascent.At now = Ascent.at(3000, 550, s);
            double expected = (before.climb() + now.climb()) / 2 * 0.05;
            assertEquals(expected, now.height() - before.height(), Math.max(0.1, 1e-4 * now.height()), "at " + s);
            assertTrue(s < 135, "still rising after " + s);
            before = now;
        }
    }

    /** A client draws up to 0.15 s behind the newest state, on the orbit through it: that must look the same. */
    @Test
    void theOrbitThroughEachStateFollowsTheWay() {
        for (double s = 1; s < 133; s += 0.5) {
            CoastingOrbit orbit = new CoastingOrbit(state(Ascent.at(3000, 550, s), 0, T), Bodies.CATALOG);
            var drawn = (CoastingOrbit.At) orbit.stateAt(T - 150_000);
            Ascent.At was = Ascent.at(3000, 550, s - 0.15);
            double off = drawn.state().state().position().minus(
                    state(was, 0, T - 150_000).state().position()).norm();
            assertTrue(off < 1e-3 * was.height(), off + " m off at " + was.height());
        }
    }

    @Test
    void itEndsOnACircularOrbitFromEverySite() {
        try {
            for (Site.Spot spot : Site.Spot.values()) {
                Site.use(spot);
                double height = 0.99 * Ascent.TOP;
                StateVector s = state(new Ascent.At(height, 0, true), Ascent.eastward(height), T).state();
                double mu = Bodies.CATALOG.body(spacemod.bodies.BodyCatalog.EARTH).mu();
                assertEquals(1, s.velocity().norm() * s.velocity().norm() * s.position().norm() / mu, 1e-9);
                assertEquals(0, s.velocity().dot(s.position()) / s.position().norm() / s.velocity().norm(), 1e-9);
            }
        } finally {
            Site.use(Site.Spot.SAHARA);
        }
    }
}
