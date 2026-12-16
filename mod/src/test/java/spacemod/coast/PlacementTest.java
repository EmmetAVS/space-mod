package spacemod.coast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class PlacementTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final Body EARTH = CATALOG.body(BodyCatalog.EARTH);
    private static final Body MOON = CATALOG.body(BodyCatalog.MOON);
    private static final Body SUN = CATALOG.body(BodyCatalog.SUN);

    private static String circular(Body body, double km) {
        return Placement.refusal(body, Placement.circular(body, km * 1000, 0));
    }

    /** The state at apoapsis of an ellipse with these radii, by vis-viva. */
    private static StateVector atApoapsis(Body body, double periapsis, double apoapsis) {
        double speed = Math.sqrt(body.mu() * 2 * periapsis / (apoapsis * (periapsis + apoapsis)));
        return new StateVector(new Vector3(apoapsis, 0, 0), new Vector3(0, speed, 0));
    }

    private static void refused(String reason, String expected) {
        assertTrue(reason != null && reason.contains(expected), String.valueOf(reason));
    }

    @Test
    void circularFormula() {
        StateVector state = Placement.circular(EARTH, 400_000, 90);
        assertEquals(6_771_008.8, state.position().x(), 1e-6);
        assertEquals(0, state.velocity().y(), 1e-9);
        assertEquals(7672.594, state.velocity().z(), 1e-3);
    }

    @Test
    void periapsisMustClearTheAtmosphereByAKilometre() {
        assertNull(circular(EARTH, 101));
        for (double inclination : new double[] {0, 23, 51.6, 90, 137, 180}) {
            assertNull(Placement.refusal(EARTH, Placement.circular(EARTH, 101_000, inclination)));
        }
        refused(circular(EARTH, 100.99), "periapsis");
        refused(circular(EARTH, 90), "periapsis");
    }

    @Test
    void anAirlessBodyNeedsOnlyAKilometreOverItsSurface() {
        assertNull(circular(MOON, 1));
        refused(circular(MOON, 0.99), "periapsis");
        assertNull(circular(SUN, 1));
        refused(circular(SUN, 0.99), "periapsis");
    }

    @Test
    void theWholeOrbitCounts() {
        refused(Placement.refusal(EARTH, atApoapsis(EARTH, EARTH.radius() + 90_000, 30_000_000)), "periapsis");
        assertNull(Placement.refusal(EARTH, atApoapsis(EARTH, EARTH.radius() + 101_100, 30_000_000)));
    }

    @Test
    void onlyClosedOrbits() {
        double escape = Math.sqrt(2 * EARTH.mu() / 7e6);
        refused(Placement.refusal(EARTH, new StateVector(
                new Vector3(7e6, 0, 0), new Vector3(0, escape * 1.001, 0))), "not closed");
    }

    @Test
    void radialAndCentralStatesAreRefused() {
        refused(Placement.refusal(EARTH, new StateVector(
                new Vector3(7e6, 0, 0), new Vector3(100, 0, 0))), "periapsis");
        refused(Placement.refusal(EARTH, new StateVector(Vector3.ZERO, new Vector3(0, 7000, 0))), "periapsis");
    }

    @Test
    void apoapsisLimit() {
        assertNull(Placement.refusal(SUN, atApoapsis(SUN, 1e11, 0.999999e12)));
        refused(Placement.refusal(SUN, atApoapsis(SUN, 1e11, 1.000001e12)), "apoapsis");
        refused(circular(EARTH, 1.1e9), "apoapsis");
    }

    @Test
    void nonFiniteNumbers() {
        refused(Placement.refusal(EARTH, new StateVector(
                new Vector3(Double.NaN, 0, 0), new Vector3(0, 7000, 0))), "finite");
        refused(Placement.refusal(EARTH, new StateVector(
                new Vector3(7e6, 0, 0), new Vector3(0, Double.POSITIVE_INFINITY, 0))), "finite");
    }

    @Test
    void shapeOfAnEllipse() {
        Placement.Shape shape = Placement.shape(EARTH.mu(), atApoapsis(EARTH, 7e6, 9e6));
        assertEquals(7e6, shape.periapsis(), 1e-3);
        assertEquals(9e6, shape.apoapsis(), 1e-3);
        assertEquals(2 * Math.PI * Math.sqrt(8e6 * 8e6 * 8e6 / EARTH.mu()), shape.periodSeconds(), 1e-6);
        assertEquals(5544.866,
                Placement.shape(EARTH.mu(), Placement.circular(EARTH, 400_000, 0)).periodSeconds(), 1e-3);
    }
}
