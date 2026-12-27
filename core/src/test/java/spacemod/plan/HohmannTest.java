package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.FlightState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R7, with the reference cases of the spec. */
class HohmannTest {
    private static final TransferPlanner PLANNER = new TransferPlanner(Fixtures.CATALOG);
    private static final StateVector LEO =
            Fixtures.orbit(Fixtures.EARTH, 6.771e6, 0, 51.6, 0, 0, 20);
    private static final Craft CRAFT =
            Fixtures.craft(BodyCatalog.EARTH, Fixtures.LARGE, LEO, 15000);

    private static void reference(double radius, double first, double second, double seconds) {
        Transfer t = PLANNER.hohmann(CRAFT, 1_000_000, radius).orElseThrow();
        assertEquals(BodyCatalog.EARTH, t.body());
        assertEquals(1_000_000, t.departure());
        assertEquals(seconds * 1e6, t.arrival() - t.departure(), 1.0);
        assertEquals(0, t.revolutions());
        assertEquals(t.departure(), t.nodes().get(0).time());
        assertEquals(t.arrival(), t.nodes().get(1).time());
        assertEquals(first, t.nodes().get(0).deltaV().norm(), 1e-6);
        assertEquals(second, t.nodes().get(1).deltaV().norm(), 1e-6);
        assertEquals(first + second, t.totalDeltaV(), 2e-6);
    }

    @Test
    void referenceCases() {
        reference(6791000, 5.655340, 5.651171, 2778.571679);
        reference(42164000, 2399.467840, 1457.221004, 19044.316206);
    }

    /** R7: after both nodes, at once, the orbit is the circle asked for. */
    private static void arrives(Craft craft, long departure, double radius) {
        String body = craft.body();
        double mu = Fixtures.mu(body);
        Transfer t = PLANNER.hohmann(craft, departure, radius).orElseThrow();
        StateVector before = Fixtures.coast(body, 0, craft.state().state(), departure);
        ManoeuvreNode leave = t.nodes().get(0);
        Vector3 v1 = before.velocity().plus(leave.inertial(before));
        double r1 = before.position().norm();
        double a = (r1 + radius) / 2;
        assertEquals(Math.sqrt(mu * (2 / r1 - 1 / a)), v1.norm(), 1e-9 * v1.norm() + 1e-6);
        // Horizontal, in the direction of motion, in the plane of the orbit.
        assertEquals(0, v1.dot(before.position()) / v1.norm() / r1, 1e-9);
        assertTrue(before.position().cross(v1)
                .dot(before.position().cross(before.velocity())) > 0);
        assertEquals(departure + Math.round(Math.PI * Math.sqrt(a * a * a / mu) * 1e6),
                t.arrival(), 1.0);
        StateVector there = Fixtures.coast(body, departure,
                new StateVector(before.position(), v1), t.arrival());
        Vector3 v2 = there.velocity().plus(t.nodes().get(1).inertial(there));
        assertEquals(radius, there.position().norm(), 0.1 + 1e-8 * radius);
        Vector3 h = there.position().cross(there.velocity());
        Vector3 circular = h.cross(there.position())
                .scale(Math.sqrt(mu / radius) / (h.norm() * there.position().norm()));
        assertTrue(v2.minus(circular).norm() <= 1e-4);
        assertEquals(t.nodes().get(0).deltaV().norm() + t.nodes().get(1).deltaV().norm(),
                t.totalDeltaV());
    }

    @Test
    void inwardsOutwardsLevelAndFromEllipses() {
        arrives(CRAFT, 0, 6.6e6);
        arrives(CRAFT, 12_345_678, 7.5e6);
        arrives(CRAFT, 5_000_000, 6.771e6);
        Random random = new Random(3);
        for (int i = 0; i < 2_000; i++) {
            String body = Fixtures.BODIES[i % 3];
            double mu = Fixtures.mu(body);
            double low = 1.2 * Fixtures.CATALOG.body(body).radius();
            double a = Fixtures.logUniform(random, 2 * low, 100 * low);
            StateVector state = Fixtures.orbit(mu, a, 0.5 * random.nextDouble(),
                    180 * random.nextDouble(), 360 * random.nextDouble(),
                    360 * random.nextDouble(), 360 * random.nextDouble());
            Craft craft = Fixtures.craft(body, Fixtures.LARGE, state, 1000);
            long departure = (long) (random.nextDouble() * 1e10);
            arrives(craft, departure, Fixtures.logUniform(random, low, 100 * low));
        }
    }

    @Test
    void theClosedFormFromACircularOrbit() {
        double mu = Fixtures.EARTH;
        for (double radius : new double[] {6.5e6, 6.8e6, 2e7, 4e8}) {
            double r = 6.771e6;
            double a = (r + radius) / 2;
            double expected = Math.abs(Math.sqrt(mu * (2 / r - 1 / a)) - Math.sqrt(mu / r))
                    + Math.abs(Math.sqrt(mu / radius) - Math.sqrt(mu * (2 / radius - 1 / a)));
            assertEquals(expected, PLANNER.hohmann(CRAFT, 0, radius).orElseThrow().totalDeltaV(),
                    1e-4);
        }
    }

    @Test
    void emptyWithoutAStateOrADirectionOfMotion() {
        for (Vector3 velocity : new Vector3[] {Vector3.ZERO, new Vector3(-100, 0, 0)}) {
            Craft radial = Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL,
                    new StateVector(new Vector3(7e6, 0, 0), velocity), 100);
            assertTrue(PLANNER.hohmann(radial, 0, 8e6).isEmpty());
            assertTrue(PLANNER.hohmann(radial, 5_000_000, 8e6).isEmpty());
        }
        for (double radius : new double[] {Double.MIN_VALUE, 1e-3, 1e100, Double.MAX_VALUE}) {
            assertDoesNotThrow(() -> PLANNER.hohmann(CRAFT, 0, radius));
        }
        assertDoesNotThrow(() -> PLANNER.hohmann(CRAFT, Long.MAX_VALUE, 8e6));
    }

    @Test
    void argumentsThatAreNotAllowed() {
        assertThrows(NullPointerException.class, () -> PLANNER.hohmann(null, 0, 1e7));
        assertThrows(NullPointerException.class, () -> new TransferPlanner(null));
        for (double radius : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class,
                    () -> PLANNER.hohmann(CRAFT, 0, radius));
        }
        Craft later = new Craft(BodyCatalog.EARTH, Fixtures.SMALL,
                new FlightState(100, LEO, 200));
        assertThrows(IllegalArgumentException.class, () -> PLANNER.hohmann(later, 99, 1e7));
        Craft unknown = new Craft("spacemod:pluto", Fixtures.SMALL, CRAFT.state());
        assertThrows(IllegalArgumentException.class, () -> PLANNER.hohmann(unknown, 0, 1e7));
    }
}
