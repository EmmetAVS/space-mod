package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class ManoeuvreNodeTest {
    /** A circular orbit in the xy plane, turning anticlockwise, at the x axis. */
    private static final StateVector STATE =
            new StateVector(new Vector3(7e6, 0, 0), new Vector3(0, 7546, 0));

    private static void assertVector(Vector3 expected, Vector3 actual) {
        assertEquals(0, expected.minus(actual).norm(), 1e-9, () -> actual.toString());
    }

    @Test
    void progradeNormalAndRadialOnACircularOrbit() {
        assertVector(new Vector3(0, 1, 0), node(1, 0, 0).inertial(STATE));
        assertVector(new Vector3(0, 0, 1), node(0, 1, 0).inertial(STATE));
        // Radial points away from the body.
        assertVector(new Vector3(1, 0, 0), node(0, 0, 1).inertial(STATE));
    }

    private static ManoeuvreNode node(double prograde, double normal, double radial) {
        return new ManoeuvreNode(5, new Vector3(prograde, normal, radial));
    }

    @Test
    void betweenIsTheInverseOfInertial() {
        StateVector state = Fixtures.orbit(Fixtures.EARTH, 9e6, 0.3, 40, 50, 60, 70);
        Vector3 after = state.velocity().plus(new Vector3(12, -34, 56));
        ManoeuvreNode node = ManoeuvreNode.between(9, state, after);
        assertEquals(9, node.time());
        assertVector(new Vector3(12, -34, 56), node.inertial(state));
    }

    @Test
    void statesWithoutNodeAxesAndNumbersThatAreNotFiniteAreRejected() {
        StateVector atRest = new StateVector(new Vector3(7e6, 0, 0), Vector3.ZERO);
        StateVector radial = new StateVector(new Vector3(7e6, 0, 0), new Vector3(100, 0, 0));
        for (StateVector state : new StateVector[] {atRest, radial}) {
            assertThrows(IllegalArgumentException.class, () -> node(1, 0, 0).inertial(state));
            assertThrows(IllegalArgumentException.class,
                    () -> ManoeuvreNode.between(0, state, Vector3.ZERO));
        }
        assertThrows(IllegalArgumentException.class, () -> node(Double.NaN, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> ManoeuvreNode.between(0, STATE,
                new Vector3(Double.POSITIVE_INFINITY, 0, 0)));
        assertThrows(NullPointerException.class, () -> new ManoeuvreNode(0, null));
        assertThrows(NullPointerException.class, () -> node(1, 0, 0).inertial(null));
        assertThrows(NullPointerException.class, () -> ManoeuvreNode.between(0, STATE, null));
    }
}
