package spacemod.coast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.CoastingOrbit.At;
import spacemod.coast.CoastingOrbit.Failed;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class CoastingOrbitTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final long DAY = 86_400_000_000L;
    private static final long LIMIT = 1L << 62;
    private static final double MU = 3.98600435507e14;
    private static final double R = 6_771_008.8;

    private static CoastingOrbit circular(long t0, double inclination) {
        double speed = Math.sqrt(MU / R);
        double i = Math.toRadians(inclination);
        return new CoastingOrbit(new AstroState(BodyCatalog.EARTH, t0, new StateVector(
                new Vector3(R, 0, 0), new Vector3(0, speed * Math.cos(i), speed * Math.sin(i)))), CATALOG);
    }

    private static AstroState at(CoastingOrbit orbit, long t) {
        return ((At) orbit.stateAt(t)).state();
    }

    @Test
    void circularMotionMatchesTheClosedForm() {
        double w = Math.sqrt(MU / (R * R * R));
        long t0 = 123_450_000L;
        for (double inclination : new double[] {0, 28.5, 90, 151, 180}) {
            CoastingOrbit orbit = circular(t0, inclination);
            double i = Math.toRadians(inclination);
            for (long span : new long[] {0, 1_000_000, 50_000, 1_386_200_000L, DAY, 11 * DAY + 17, 30 * DAY}) {
                double s = span / 1e6;
                double c = Math.cos(w * s);
                double n = Math.sin(w * s);
                AstroState state = at(orbit, t0 + span);
                Vector3 r = new Vector3(R * c, R * n * Math.cos(i), R * n * Math.sin(i));
                Vector3 v = new Vector3(-R * w * n, R * w * c * Math.cos(i), R * w * c * Math.sin(i));
                assertTrue(state.state().position().minus(r).norm() < 1, inclination + " position at " + s);
                assertTrue(state.state().velocity().minus(v).norm() < 0.001, inclination + " velocity at " + s);
                assertEquals(t0 + span, state.t());
            }
        }
    }

    // CORE-14 R4: a reload is a new object from the exposed anchor, whenever it happens.
    @Test
    void theStateDependsOnlyOnTheAnchor() {
        java.util.Random random = new java.util.Random(1);
        long t0 = 42_000_000L;
        CoastingOrbit busy = circular(t0, 51.6);
        AstroState anchor = busy.anchor();
        for (int k = 0; k < 200; k++) {
            long target = t0 + (long) (random.nextDouble() * (LIMIT - t0));
            AstroState shown = at(busy, target);
            assertEquals(shown, at(circular(t0, 51.6), target));
            assertEquals(shown, at(new CoastingOrbit(busy.anchor(), CATALOG), target));
            assertEquals(anchor, busy.anchor());
        }
    }

    @Test
    void keepsCoastingWithGuaranteedAccuracyUpToTheClockLimit() {
        for (long t : new long[] {30 * DAY + 1, 365 * DAY, 36_525_000 * DAY, LIMIT}) {
            assertTrue(assertInstanceOf(At.class, circular(0, 10).stateAt(t)).accuracyGuaranteed());
        }
    }

    @Test
    void aPropagationFailureIsReportedAndLeavesTheAnchor() {
        AstroState radial = new AstroState(BodyCatalog.EARTH, 0,
                new StateVector(new Vector3(R, 0, 0), new Vector3(100, 0, 0)));
        CoastingOrbit orbit = new CoastingOrbit(radial, CATALOG);
        assertInstanceOf(Failed.class, orbit.stateAt(1_000_000));
        assertEquals(radial, orbit.anchor());
    }

    @Test
    void theStateIsThatOfCoast() {
        CoastingOrbit orbit = circular(5, 63.4);
        Coast coast = Coast.of(orbit.anchor(), MU);
        for (long t : new long[] {0, 5, 6, 30 * DAY + 5, 75 * DAY + 1, LIMIT}) {
            assertEquals(((CoastResult.Success) coast.at(t)).state(), at(orbit, t));
        }
    }

    // CORE-14 R7: only a burn changes it. Eccentricity 15 is outside core's guaranteed range.
    @Test
    void askingForAnUnguaranteedStateDoesNotLoseAccuracy() {
        CoastingOrbit orbit = new CoastingOrbit(new AstroState(BodyCatalog.EARTH, 0, new StateVector(
                new Vector3(R, 0, 0), new Vector3(0, 4 * Math.sqrt(MU / R), 0))), CATALOG);
        assertFalse(((At) orbit.stateAt(DAY)).accuracyGuaranteed());
        assertFalse(((At) orbit.stateAt(200 * DAY)).accuracyGuaranteed());
        assertFalse(orbit.accuracyLost());
    }

    // A saved anchor time may be any long.
    @Test
    void anyDistanceInTimeFromTheAnchorIsAccepted() {
        assertInstanceOf(At.class, circular(Long.MIN_VALUE, 0).stateAt(Long.MAX_VALUE));
        assertInstanceOf(At.class, circular(Long.MAX_VALUE, 0).stateAt(Long.MIN_VALUE));
    }

    // The universe file cannot hold -0.0, so the anchor in use must not hold it either.
    @Test
    void theAnchorHasNoNegativeZeros() {
        CoastingOrbit orbit = new CoastingOrbit(new AstroState(BodyCatalog.EARTH, 0, new StateVector(
                new Vector3(R, -0.0, -0.0), new Vector3(-0.0, Math.sqrt(MU / R), -0.0))), CATALOG);
        assertEquals(new Vector3(R, 0.0, 0.0), orbit.anchor().state().position());
        assertEquals(0.0, orbit.anchor().state().velocity().x());
    }
}
