package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static spacemod.flight.FlightFixtures.*;

import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R3's anchor rule and R4: coasting before, between and after burns. */
class CoastingTest {
    private static StateVector kepler(StateVector from, long micros) {
        Coast coast = Coast.of(new AstroState("spacemod:earth", 0, from), EARTH);
        return ((CoastResult.Success) coast.at(micros)).state().state();
    }

    @Test
    void coastsAreBitIdenticalToCoastFromEachBoundary() {
        FlightPath path = path(EARTH, ENGINE, new FlightState(7, leo(), 15000),
                burn(300_000_007, 400_000_000, Y), burn(900_000_000, 950_000_000, Y));
        for (long t : new long[] {8, 123_456_789, 300_000_007}) {
            assertSameVectors(kepler(leo(), t - 7), success(path.at(t)).state().state());
        }
        StateVector afterFirst = success(path.at(400_000_000)).state().state();
        for (long t : new long[] {400_000_001, 700_000_003, 900_000_000}) {
            assertSameVectors(kepler(afterFirst, t - 400_000_000),
                    success(path.at(t)).state().state());
        }
        StateVector afterSecond = success(path.at(950_000_000)).state().state();
        // A duration no double holds: the old rule, micros / 1e6, would give other bits here.
        long longSpan = 29 * 86_400_000_000L + 1;
        assertSameVectors(kepler(afterSecond, longSpan),
                success(path.at(longSpan + 950_000_000)).state().state());
    }

    @Test
    void burnWithEmptyTankIsACoast() {
        FlightPath path = path(EARTH, ENGINE, anchor(leo(), 0), burn(0, 500_000_000, Y));
        FlightResult.Success result = success(path.at(321_000_001));
        assertSameVectors(kepler(leo(), 321_000_001), result.state().state());
        assertFalse(result.thrusting());
    }

    @Test
    void freeSpaceCoastIsLinear() {
        StateVector start = state(1000, -2000, 3000, 7672.6, -0.125, 31);
        FlightPath path = path(0, ENGINE, anchor(start, 10));
        long t = 2_592_000_000_000L;
        StateVector end = success(path.at(t)).state().state();
        assertSameVectors(new StateVector(end.position(), start.velocity()), end);
        Vector3 expected = start.position().plus(start.velocity().scale(t / 1e6));
        assertTrue(end.position().minus(expected).norm() <= 1e-6 + 1e-14 * expected.norm());
    }

    @Test
    void unrepresentableFreeSpaceCoastIsANumericalFailure() {
        FlightPath path = path(0, ENGINE, anchor(state(0, 0, 0, 1e306, 0, 0), 10));
        assertTrue(failure(path.at(2_000_000_000_000L)).reason()
                == FlightFailure.NUMERICAL_FAILURE);
    }

    @Test
    void anchorIsReturnedBitForBit() {
        StateVector odd = state(7e6, -0.0, 0, -0.0, 0, -0.0);
        for (double propellant : new double[] {15000, 0.0, -0.0, Double.MIN_VALUE}) {
            FlightState anchor = new FlightState(42, odd, propellant);
            FlightResult.Success result =
                    success(path(EARTH, ENGINE, anchor, burn(42, 50_000_042, X)).at(42));
            assertSameState(anchor, result.state());
            assertTrue(result.thrusting() == propellant > 0);
        }
    }

    @Test
    void craftAtRestCanIgniteAtTheAnchor() {
        StateVector rest = state(7e6, 0, 0, 0, 0, 0);
        FlightPath path = path(EARTH, ENGINE, anchor(rest, 15000), burn(0, 60_000_000, Y));
        FlightResult.Success result = success(path.at(60_000_000));
        assertTrue(result.thrusting() == false, "the burn is over at its end");
        assertTrue(result.accuracyGuaranteed());
        assertTrue(result.state().state().velocity().y() > 500);
    }

    @Test
    void radialCoastFailsAndTheFailurePersists() {
        StateVector rest = state(7e6, 0, 0, 0, 0, 0);
        FlightPath path = path(EARTH, ENGINE, anchor(rest, 15000),
                burn(10_000_000, 60_000_000, Y));
        for (long t : new long[] {1, 10_000_000, 10_000_001, 60_000_000, 500_000_000}) {
            FlightResult.Failure failure = failure(path.at(t));
            assertTrue(failure.reason() == FlightFailure.COAST_FAILED);
            assertTrue(failure.message().contains("UNSUPPORTED_RADIAL"), failure.message());
        }
        success(path.at(0));
    }

    @Test
    void radialCoastAfterExhaustionFails() {
        // Thrust straight up from rest, dry after 10 s, then a purely radial coast.
        Propulsion engine = new Propulsion(1000, 30000, 3000);
        FlightPath path = path(EARTH, engine, anchor(state(7e6, 0, 0, 0, 0, 0), 100),
                burn(0, 60_000_000, X));
        success(path.at(9_000_000));
        FlightResult.Failure failure = failure(path.at(30_000_000));
        assertTrue(failure.reason() == FlightFailure.COAST_FAILED);
        assertTrue(failure.message().contains("UNSUPPORTED_RADIAL"), failure.message());
        assertTrue(failure(path.at(90_000_000)).reason() == FlightFailure.COAST_FAILED);
    }
}
