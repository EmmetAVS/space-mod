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
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class CoastingOrbitTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final long DAY = 86_400_000_000L;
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

    @Test
    void theAnchorMovesOnlyByWholeHops() {
        long t0 = 7_000_000L;
        CoastingOrbit orbit = circular(t0, 30);
        assertFalse(orbit.advanceTo(t0 + CoastingOrbit.HOP_MICROS));
        assertTrue(orbit.advanceTo(t0 + CoastingOrbit.HOP_MICROS + 1));
        assertEquals(t0 + CoastingOrbit.HOP_MICROS, orbit.anchor().t());
        assertTrue(orbit.advanceTo(t0 + 5 * CoastingOrbit.HOP_MICROS + 99));
        assertEquals(t0 + 5 * CoastingOrbit.HOP_MICROS, orbit.anchor().t());
    }

    @Test
    void theStateDoesNotDependOnWhenItWasAskedForOrReanchored() {
        long t0 = 42_000_000L;
        java.util.Random random = new java.util.Random(1);
        for (int k = 0; k < 200; k++) {
            long target = t0 + (long) (random.nextDouble() * 400 * DAY);
            AstroState direct = at(circular(t0, 51.6), target);

            CoastingOrbit busy = circular(t0, 51.6);
            long earlier = t0 + (long) (random.nextDouble() * (target - t0));
            busy.advanceTo(t0 + (earlier - t0) / 3);
            busy.stateAt(earlier);
            busy.advanceTo(earlier);
            assertEquals(direct, at(busy, target));

            // As after a save and reload: a new object from the exposed anchor.
            CoastingOrbit reloaded = new CoastingOrbit(busy.anchor(), CATALOG);
            assertEquals(direct, at(reloaded, target));
            reloaded.advanceTo(target);
            assertEquals(direct, at(reloaded, target));
        }
    }

    @Test
    void askingAboutTheFutureDoesNotMoveTheAnchor() {
        CoastingOrbit orbit = circular(0, 0);
        AstroState anchor = orbit.anchor();
        orbit.stateAt(100 * DAY);
        assertEquals(anchor, orbit.anchor());
    }

    @Test
    void keepsCoastingForAYear() {
        assertInstanceOf(At.class, circular(0, 10).stateAt(365 * DAY));
    }

    @Test
    void aPropagationFailureIsReportedAndLeavesTheAnchor() {
        AstroState radial = new AstroState(BodyCatalog.EARTH, 0,
                new StateVector(new Vector3(R, 0, 0), new Vector3(100, 0, 0)));
        CoastingOrbit orbit = new CoastingOrbit(radial, CATALOG);
        assertInstanceOf(Failed.class, orbit.stateAt(1_000_000));
        assertFalse(orbit.advanceTo(3 * CoastingOrbit.HOP_MICROS));
        assertEquals(radial, orbit.anchor());
    }

    @Test
    void theStateAndTheAnchorAreHopCoasts() {
        CoastingOrbit orbit = circular(5, 63.4);
        AstroState anchor = orbit.anchor();
        for (long t : new long[] {5, 6, CoastingOrbit.HOP_MICROS + 5, 75 * DAY + 1}) {
            assertEquals(((CoastResult.Success) HopCoast.stateAt(anchor, MU, t)).state(), at(orbit, t));
        }
        assertTrue(orbit.advanceTo(75 * DAY + 1));
        assertEquals(((CoastResult.Success) HopCoast.reanchor(anchor, MU, 75 * DAY + 1)).state(),
                orbit.anchor());
    }

    // PERSIST-01 R7. Eccentricity 15 is outside core's guaranteed range.
    @Test
    void accuracyLostIsSetByAnUnguaranteedHopAndSticks() {
        CoastingOrbit orbit = new CoastingOrbit(new AstroState(BodyCatalog.EARTH, 0, new StateVector(
                new Vector3(R, 0, 0), new Vector3(0, 4 * Math.sqrt(MU / R), 0))), CATALOG);
        assertFalse(((At) orbit.stateAt(DAY)).accuracyGuaranteed());
        assertFalse(orbit.accuracyLost(), "asking does not move the anchor");
        assertFalse(orbit.advanceTo(DAY));
        assertFalse(orbit.accuracyLost());
        assertTrue(orbit.advanceTo(31 * DAY));
        assertTrue(orbit.accuracyLost());
        orbit.advanceTo(200 * DAY);
        assertTrue(orbit.accuracyLost());
    }

    @Test
    void aGuaranteedHopKeepsAccuracy() {
        CoastingOrbit orbit = circular(0, 10);
        assertTrue(orbit.advanceTo(100 * DAY));
        assertFalse(orbit.accuracyLost());
        assertEquals(3 * CoastingOrbit.HOP_MICROS, orbit.anchor().t());
    }

    // A saved anchor time may be any long.
    @Test
    void aTimeTooFarFromTheAnchorIsAFailureNotAnException() {
        CoastingOrbit orbit = circular(Long.MIN_VALUE, 0);
        assertInstanceOf(Failed.class, orbit.stateAt(1_000_000));
    }

    // The universe file cannot hold -0.0, so the anchor in use must not hold it either.
    @Test
    void theAnchorHasNoNegativeZeros() {
        CoastingOrbit orbit = new CoastingOrbit(new AstroState(BodyCatalog.EARTH, 0, new StateVector(
                new Vector3(R, -0.0, -0.0), new Vector3(-0.0, Math.sqrt(MU / R), -0.0))), CATALOG);
        assertEquals(new Vector3(R, 0.0, 0.0), orbit.anchor().state().position());
        assertEquals(0.0, orbit.anchor().state().velocity().x());
        orbit.advanceTo(100 * DAY);
        StateVector hopped = orbit.anchor().state();
        for (double value : new double[] {hopped.position().z(), hopped.velocity().z()}) {
            assertEquals(Double.doubleToLongBits(value + 0.0), Double.doubleToLongBits(value));
        }
    }
}
