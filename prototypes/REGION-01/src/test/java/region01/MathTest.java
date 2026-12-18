package region01;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import region01.math.Excursion;
import region01.math.Origin;
import region01.math.RegionMath;
import region01.math.RelativeReference;
import region01.math.Scenarios;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class MathTest {
    private static final Body EARTH = Bodies.CATALOG.body(BodyCatalog.EARTH);
    private static final double R = EARTH.radius() + 400_000;
    private static final double N = Math.sqrt(EARTH.mu() / (R * R * R));
    private static final double PERIOD = 2 * Math.PI / N;

    private static long[] oneOrbit() {
        long[] times = new long[201];
        for (int k = 0; k < times.length; k++) {
            times[k] = Math.round(PERIOD * k / 200 * 1e6);
        }
        return times;
    }

    private static AstroState earth(StateVector state) {
        return new AstroState(EARTH.id(), 0, state);
    }

    private static Vector3 position(AstroState state, long t) {
        return ((CoastingOrbit.At) new CoastingOrbit(state, Bodies.CATALOG).stateAt(t)).state().state().position();
    }

    @Test
    void referenceMatchesPhaseOffsetClosedForm() {
        StateVector a = Placement.circular(EARTH, 400_000, 0);
        for (double separation : new double[] {50, 10_000}) {
            double phi = separation / R;
            long[] times = oneOrbit();
            List<StateVector> got = RelativeReference.relativeStates(earth(a), earth(Scenarios.aboutZ(a, phi)),
                    EARTH.mu(), times, 0.05);
            for (int k = 0; k < times.length; k++) {
                double theta = N * times[k] / 1e6;
                double chord = 2 * R * Math.sin(phi / 2);
                Vector3 want = new Vector3(-chord * Math.sin(theta + phi / 2), chord * Math.cos(theta + phi / 2), 0);
                double error = got.get(k).position().minus(want).norm();
                assertTrue(error < 1e-6, "separation " + separation + " at sample " + k + ": " + error);
            }
        }
    }

    @Test
    void referenceMatchesTiltedPlaneClosedForm() {
        StateVector a = Placement.circular(EARTH, 400_000, 0);
        double tilt = 100 / R;
        long[] times = oneOrbit();
        List<StateVector> got = RelativeReference.relativeStates(earth(a), earth(Scenarios.aboutX(a, tilt)),
                EARTH.mu(), times, 0.05);
        for (int k = 0; k < times.length; k++) {
            double out = R * Math.sin(N * times[k] / 1e6);
            double half = Math.sin(tilt / 2);
            Vector3 want = new Vector3(0, -2 * half * half * out, Math.sin(tilt) * out);
            double error = got.get(k).position().minus(want).norm();
            assertTrue(error < 1e-6, "at sample " + k + ": " + error);
        }
    }

    @Test
    void scenariosHaveTheIntendedSeparations() {
        for (String name : new String[] {"pair", "kick", "far", "tilted"}) {
            Scenarios.Pair pair = Scenarios.of(name, Bodies.CATALOG, 0);
            // The same orbit: constant separation all the way round, B behind A.
            for (long t : oneOrbit()) {
                assertEquals(50, position(pair.b(), t).minus(position(pair.a(), t)).norm(), 1e-3, name);
            }
            assertTrue(pair.b().state().position().minus(pair.a().state().position())
                    .dot(pair.a().state().velocity()) < 0, name + ": B should trail");
        }
        Scenarios.Pair tilted = Scenarios.of("tilted", Bodies.CATALOG, 0);
        Vector3 normal = tilted.a().state().position().cross(tilted.a().state().velocity());
        assertEquals(75, Math.toDegrees(Math.acos(normal.z() / normal.norm())), 1e-9);
    }

    @Test
    void driftOvertakesSlowlyAndPassesAtTheStatedDistance() {
        Scenarios.Pair pair = Scenarios.of("drift", Bodies.CATALOG, 0);
        double nearest = Double.POSITIVE_INFINITY;
        long when = 0;
        double fastest = 0;
        Vector3 previous = null;
        for (long t = 0; t <= 2_400_000_000L; t += 1_000_000) {
            Vector3 d = position(pair.b(), t).minus(position(pair.a(), t));
            if (d.norm() < nearest) {
                nearest = d.norm();
                when = t;
            }
            if (previous != null) {
                fastest = Math.max(fastest, d.minus(previous).norm());
            }
            previous = d;
        }
        assertEquals(60, nearest, 0.5);
        // 1.5 n Δa is 0.10 m/s: 120 m closed in about 20 minutes of game time.
        assertTrue(when > 1_000_000_000L && when < 1_400_000_000L, "closest at " + when);
        assertTrue(fastest < 0.2, "fastest " + fastest);
    }

    @Test
    void crossGoesAHundredMetresOutOfPlaneAndBack() {
        Scenarios.Pair pair = Scenarios.of("cross", Bodies.CATALOG, 0);
        double most = 0;
        double least = 0;
        for (long t : oneOrbit()) {
            double z = position(pair.b(), t).z() - position(pair.a(), t).z();
            most = Math.max(most, z);
            least = Math.min(least, z);
        }
        assertEquals(100, most, 0.1);
        assertEquals(-100, least, 0.1);
        assertEquals(0, position(pair.b(), 0).z(), 0.01);
    }

    @Test
    void mappingFollowsCore02WorkedExample() {
        AstroState origin = new AstroState(EARTH.id(), 0,
                new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 7546.053290107542, 0)));
        AstroState craft = new AstroState(EARTH.id(), 0,
                new StateVector(new Vector3(7_000_100, 50, 20), new Vector3(0, 7548.053290107542, -1)));
        Vector3 anchor = new Vector3(10_000, 128, 0);
        assertEquals(new Vector3(10_100, 148, -50), RegionMath.nativePosition(anchor, origin, craft));
        Vector3 u = RegionMath.nativeVelocity(anchor, origin, craft);
        assertEquals(0, u.x(), 1e-9);
        assertEquals(-1, u.y(), 1e-9);
        assertEquals(-2, u.z(), 1e-9);
        // Recentring with Δr_O = (0, 100, 0) shifts n by (0, 0, +100).
        AstroState moved = new AstroState(EARTH.id(), 0, new StateVector(
                origin.state().position().plus(new Vector3(0, 100, 0)), origin.state().velocity()));
        RegionMath.Change change = RegionMath.Change.between(origin, moved);
        assertEquals(new Vector3(0, 0, 100), change.shift());
        assertEquals(new Vector3(10_100, 148, 50), RegionMath.nativePosition(anchor, moved, craft));
    }

    @Test
    void originRules() {
        Scenarios.Pair pair = Scenarios.of("cross", Bodies.CATALOG, 0);
        Map<String, AstroState> states = Map.of("a", pair.a(), "b", pair.b());
        Origin follow = Origin.follow("b");
        assertEquals(Optional.of(pair.b()), follow.at(0, id -> Optional.ofNullable(states.get(id))));

        AstroState mean = RegionMath.mean(List.of(pair.a(), pair.b()));
        Vector3 halfway = pair.b().state().position().minus(pair.a().state().position()).scale(0.5);
        assertTrue(mean.state().position().minus(pair.a().state().position()).minus(halfway).norm() < 1e-8);
        Origin coasting = Origin.coasting(mean);
        // A coasting reference is its own orbit, whatever the members do.
        long t = 1_000_000_000L;
        AstroState later = coasting.at(t, id -> Optional.empty()).orElseThrow();
        assertTrue(later.state().position().minus(position(mean, t)).norm() < 1e-6);
    }

    @Test
    void driftMovesTheMeanBackWithoutAnyJump() {
        Vector3 anchor = new Vector3(0, 128, 0);
        AstroState origin = Scenarios.of("pair", Bodies.CATALOG, 0).a();
        AstroState craft = new AstroState(EARTH.id(), 0, new StateVector(
                origin.state().position().plus(new Vector3(100, 0, 0)),
                origin.state().velocity().plus(new Vector3(0, 0, 0.5))));
        Vector3 mean = RegionMath.nativePosition(anchor, origin, craft);
        Vector3 velocity = RegionMath.nativeVelocity(anchor, origin, craft);
        AstroState drifting = RegionMath.driftStart(origin, anchor, mean, velocity, 2);
        assertEquals(0, RegionMath.Change.between(origin, drifting).shift().norm());
        assertEquals(mean, RegionMath.nativePosition(anchor, drifting, craft));
        Vector3 after = RegionMath.nativeVelocity(anchor, drifting, craft);
        assertTrue(after.minus(anchor.minus(mean).scale(2 / 100.0)).norm() < 1e-9, "velocity " + after);
        assertTrue(!RegionMath.driftArrived(anchor, mean, after, 2));
        assertTrue(RegionMath.driftArrived(anchor, anchor.plus(new Vector3(3, 0, 0)), after, 2));
        AstroState stopped = RegionMath.driftStop(drifting, after);
        assertTrue(RegionMath.nativeVelocity(anchor, stopped, craft).norm() < 1e-9);
    }

    @Test
    void automaticRecentringLimits() {
        Vector3 anchor = new Vector3(10, 128, 10);
        assertTrue(!RegionMath.tooFar(anchor, new Vector3(50, 150, 50), 64, 32));
        assertTrue(RegionMath.tooFar(anchor, new Vector3(60, 128, 60), 64, 32));
        assertTrue(RegionMath.tooFar(anchor, new Vector3(10, 161, 10), 64, 32));
    }

    @Test
    void verticalExcursionFollowsInclination() {
        assertEquals(100 * Math.sin(Math.toRadians(52)), Excursion.largestVertical(100, 52, false), 0.1);
        assertEquals(100 * Math.cos(Math.toRadians(52)), Excursion.largestVertical(100, 52, true), 0.1);
    }
}
