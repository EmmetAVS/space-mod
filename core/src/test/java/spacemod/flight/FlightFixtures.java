package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Shared values and assertions for the powered-flight tests. */
final class FlightFixtures {
    static final double EARTH = 3.98600435507e14;
    static final Propulsion ENGINE = new Propulsion(5000, 200000, 3400);
    static final Vector3 X = new Vector3(1, 0, 0);
    static final Vector3 Y = new Vector3(0, 1, 0);

    private FlightFixtures() {}

    static StateVector state(double x, double y, double z, double vx, double vy, double vz) {
        return new StateVector(new Vector3(x, y, z), new Vector3(vx, vy, vz));
    }

    static StateVector leo() {
        return state(6771000, 0, 0, 0, 7672.6, 0);
    }

    static FlightState anchor(StateVector state, double propellant) {
        return new FlightState(0, state, propellant);
    }

    static Burn burn(long start, long end, Vector3 direction) {
        return new Burn(start, end, 1.0, direction, Vector3.ZERO);
    }

    static FlightPath path(double mu, Propulsion propulsion, FlightState anchor, Burn... burns) {
        return new FlightPath(mu, propulsion, anchor, List.of(burns));
    }

    static FlightResult.Success success(FlightResult result) {
        return assertInstanceOf(FlightResult.Success.class, result, result::toString);
    }

    static FlightResult.Failure failure(FlightResult result) {
        return assertInstanceOf(FlightResult.Failure.class, result, result::toString);
    }

    static void assertBits(double expected, double actual, String what) {
        assertEquals(Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(actual),
                () -> what + ": expected " + expected + " but was " + actual);
    }

    /** Position, velocity and propellant equal as raw doubles. */
    static void assertSameState(FlightState expected, FlightState actual) {
        assertEquals(expected.time(), actual.time());
        assertSameVectors(expected.state(), actual.state());
        assertBits(expected.propellant(), actual.propellant(), "propellant at " + actual.time());
    }

    static void assertSameVectors(StateVector expected, StateVector actual) {
        assertBits(expected.position().x(), actual.position().x(), "r.x");
        assertBits(expected.position().y(), actual.position().y(), "r.y");
        assertBits(expected.position().z(), actual.position().z(), "r.z");
        assertBits(expected.velocity().x(), actual.velocity().x(), "v.x");
        assertBits(expected.velocity().y(), actual.velocity().y(), "v.y");
        assertBits(expected.velocity().z(), actual.velocity().z(), "v.z");
    }

    /** Position and velocity within the given absolute limits. */
    static void assertNear(StateVector expected, StateVector actual, double metres, double mps) {
        double dr = expected.position().minus(actual.position()).norm();
        double dv = expected.velocity().minus(actual.velocity()).norm();
        assertTrue(dr <= metres, "position error " + dr + " m exceeds " + metres);
        assertTrue(dv <= mps, "velocity error " + dv + " m/s exceeds " + mps);
    }
}
