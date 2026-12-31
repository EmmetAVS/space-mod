package spacemod.bodies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static spacemod.bodies.BodyCatalog.EARTH;
import static spacemod.bodies.BodyCatalog.EPOCH_UT;
import static spacemod.bodies.BodyCatalog.MOON;
import static spacemod.bodies.BodyCatalog.SUN;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.motion.ExactPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Checks the catalog against the model stated in the BODY-01 spec, with values from the spec. */
class BodyCatalogTest {

    private final BodyCatalog catalog = new BodyCatalog();

    /** R4 as written, with angles in degrees and the true mean anomaly. */
    private record Expected(double a, double e, double i, double node, double argp, double m0,
            double orbitMu) {
        double periodSeconds() {
            return 2 * Math.PI * Math.sqrt(a * a * a / orbitMu);
        }
    }

    private static Expected expected(String id) {
        return id.equals(EARTH)
                ? new Expected(149_597_870_700.0, 0.0167086, 0, 0, 102.9372,
                        100.46435 - 102.9372, 1.3271244e20 + 3.98600435507e14)
                : new Expected(384_400_000.0, 0.0549, 5.145, 125.08, 318.15, 135.27,
                        3.98600435507e14 + 4.902800118e12);
    }

    @Test
    void constants() {
        assertBody(SUN, null, 1.3271244e20, 695_700_000.0, null);
        assertBody(EARTH, SUN, 3.98600435507e14, 6_371_008.8, 100_000.0);
        assertBody(MOON, EARTH, 4.902800118e12, 1_737_400.0, null);
        assertEquals(3, catalog.bodies().size());
    }

    private void assertBody(String id, String parent, double mu, double radius, Double atmosphere) {
        Body b = catalog.body(id);
        assertEquals(parent, b.parentId());
        assertEquals(mu, b.mu());
        assertEquals(radius, b.radius());
        assertEquals(atmosphere, b.atmosphereLimit());
        assertFalse(b.muProvenance().isBlank());
        assertFalse(b.radiusProvenance().isBlank());
        if (atmosphere == null) {
            assertNull(b.atmosphereProvenance());
        } else {
            assertFalse(b.atmosphereProvenance().isBlank());
        }
        if (parent != null) {
            assertFalse(b.orbit().provenance().isBlank());
        }
    }

    @Test
    void orbitParameterIsTheSumOfBoth() {
        assertEquals(4.03503235625e14, catalog.orbitMu(MOON));
        assertEquals(1.3271244e20 + 3.98600435507e14, catalog.orbitMu(EARTH));
        assertThrows(IllegalArgumentException.class, () -> catalog.orbitMu(SUN));
        assertThrows(IllegalArgumentException.class, () -> catalog.orbitMu("nope"));
        assertThrows(NullPointerException.class, () -> catalog.orbitMu(null));
    }

    /** BODY-03 R2: every instant is one span from the state at the epoch. */
    @ParameterizedTest
    @ValueSource(strings = {EARTH, MOON})
    void statesAreExactPropagationFromTheEpochWithTheOrbitParameter(String id) {
        StateVector anchor = catalog.state(id, EPOCH_UT);
        Random random = new Random(1359);
        for (int i = 0; i < 20_000; i++) {
            long t = switch (i) {
                case 0 -> Long.MAX_VALUE;
                case 1 -> Long.MIN_VALUE;
                default -> i % 2 == 0 ? random.nextLong()
                        : random.nextLong(-2_592_000_000_000L, 2_592_000_000_000L);
            };
            PropagationResult expected =
                    ExactPropagation.propagate(anchor, catalog.orbitMu(id), t - EPOCH_UT);
            assertEquals(((PropagationResult.Success) expected).state(), catalog.state(id, t),
                    "t = " + t);
        }
    }

    @Test
    void sunIsAtRestAtItsOrigin() {
        assertEquals(new StateVector(Vector3.ZERO, Vector3.ZERO), catalog.state(SUN, 123_456_789L));
    }

    @ParameterizedTest
    @ValueSource(strings = {EARTH, MOON})
    void distanceAtEpoch(String id) {
        Expected x = expected(id);
        double m = Math.toRadians(x.m0);
        double ea = m;
        for (int k = 0; k < 100; k++) {
            ea = m + x.e * Math.sin(ea);
        }
        double nu = 2 * Math.atan2(Math.sqrt(1 + x.e) * Math.sin(ea / 2),
                Math.sqrt(1 - x.e) * Math.cos(ea / 2));
        double r = x.a * (1 - x.e * x.e) / (1 + x.e * Math.cos(nu));
        assertEquals(r, catalog.state(id, EPOCH_UT).position().norm(), 1e-9 * r);
    }

    @ParameterizedTest
    @ValueSource(strings = {EARTH, MOON})
    void apsidalDistances(String id) {
        Expected x = expected(id);
        double n = 2 * Math.PI / x.periodSeconds();
        double toPeriapsis = -Math.IEEEremainder(Math.toRadians(x.m0), 2 * Math.PI) / n;
        long peri = EPOCH_UT + Math.round(1e6 * toPeriapsis);
        long apo = EPOCH_UT + Math.round(1e6 * (toPeriapsis + x.periodSeconds() / 2));
        assertEquals(x.a * (1 - x.e), catalog.state(id, peri).position().norm(), 1e-6 * x.a);
        assertEquals(x.a * (1 + x.e), catalog.state(id, apo).position().norm(), 1e-6 * x.a);
    }

    /**
     * Pins all six elements, not only the distance: the angular momentum fixes i and Ω, and the
     * eccentricity vector fixes e and ω. In particular R4's 100.46435° for the Earth is a mean
     * longitude and must not be used as the mean anomaly.
     */
    @ParameterizedTest
    @ValueSource(strings = {EARTH, MOON})
    void stateMatchesAllElements(String id) {
        Expected x = expected(id);
        StateVector s = catalog.state(id, EPOCH_UT);
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        Vector3 h = r.cross(v);
        double i = Math.toRadians(x.i);
        double node = Math.toRadians(x.node);
        double w = Math.toRadians(x.argp);
        Vector3 normal = new Vector3(Math.sin(i) * Math.sin(node), -Math.sin(i) * Math.cos(node),
                Math.cos(i));
        assertClose(normal, h.scale(1 / h.norm()), 1e-12);
        Vector3 toPeri = new Vector3(
                Math.cos(node) * Math.cos(w) - Math.sin(node) * Math.sin(w) * Math.cos(i),
                Math.sin(node) * Math.cos(w) + Math.cos(node) * Math.sin(w) * Math.cos(i),
                Math.sin(w) * Math.sin(i));
        Vector3 ecc = v.cross(h).scale(1 / x.orbitMu).minus(r.scale(1 / r.norm()));
        assertClose(toPeri.scale(x.e), ecc, 1e-11);
        double a = 1 / (2 / r.norm() - v.dot(v) / x.orbitMu);
        assertEquals(x.a, a, 1e-11 * x.a);
        double eCosE = 1 - r.norm() / a;
        double eSinE = r.dot(v) / Math.sqrt(x.orbitMu * a);
        double m = Math.atan2(eSinE, eCosE) - eSinE;
        assertEquals(0, Math.IEEEremainder(m - Math.toRadians(x.m0), 2 * Math.PI), 1e-10);
    }

    /** One period (R7.4), and the longer spans behind the accuracy note in BodyCatalog. */
    @ParameterizedTest
    @ValueSource(strings = {EARTH, MOON})
    void periodicity(String id) {
        Expected x = expected(id);
        Vector3 start = catalog.state(id, EPOCH_UT).position();
        for (int periods : new int[] {1, -1, 10, 100, 1000, -1000}) {
            long t = EPOCH_UT + Math.round(1e6 * periods * x.periodSeconds());
            double error = catalog.state(id, t).position().minus(start).norm();
            assertEquals(0, error, 1e-6 * x.a, periods + " periods");
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {-86_400_000_000L, 0, 50_000, 1_234_567_890_123L, 31_557_600_000_000L})
    void framesCompose(long t) {
        StateVector earth = catalog.state(EARTH, t);
        StateVector moon = catalog.state(MOON, t);
        StateVector moonFromSun = catalog.stateRelativeTo(MOON, SUN, t);
        assertClose(earth.position().plus(moon.position()), moonFromSun.position(), 1);
        assertClose(earth.velocity().plus(moon.velocity()), moonFromSun.velocity(), 1e-9);

        StateVector craft = new StateVector(new Vector3(2e6, -3e5, 4e4), new Vector3(10, 1600, -5));
        StateVector inSun = catalog.toAncestorFrame(craft, MOON, SUN, t);
        assertClose(moonFromSun.position().plus(craft.position()), inSun.position(), 1);
        StateVector back = catalog.fromAncestorFrame(inSun, SUN, MOON, t);
        assertClose(craft.position(), back.position(), 1);
        assertClose(craft.velocity(), back.velocity(), 1e-9);
    }

    @Test
    void rejectsUnknownBodiesAndNonAncestors() {
        assertThrows(IllegalArgumentException.class, () -> catalog.body("spacemod:vulcan"));
        assertThrows(IllegalArgumentException.class, () -> catalog.stateRelativeTo(EARTH, MOON, 0));
    }

    @Test
    void deterministicInAnyCallOrder() {
        List<Long> times = List.of(0L, 7_777_777_777L, -42L, 31_557_600_000_000L);
        BodyCatalog other = new BodyCatalog();
        for (long t : times.reversed()) {
            other.state(MOON, t);
            other.state(EARTH, t);
        }
        for (long t : times) {
            for (String id : List.of(EARTH, MOON)) {
                StateVector first = catalog.state(id, t);
                assertBitIdentical(first, catalog.state(id, t));
                assertBitIdentical(first, other.state(id, t));
                assertBitIdentical(first, new BodyCatalog().state(id, t));
            }
        }
    }

    private static void assertClose(Vector3 expected, Vector3 actual, double tolerance) {
        assertEquals(0, actual.minus(expected).norm(), tolerance,
                () -> "expected " + expected + " but was " + actual);
    }

    private static void assertBitIdentical(StateVector expected, StateVector actual) {
        assertArrayBits(expected.position(), actual.position());
        assertArrayBits(expected.velocity(), actual.velocity());
    }

    private static void assertArrayBits(Vector3 expected, Vector3 actual) {
        assertEquals(Double.doubleToRawLongBits(expected.x()), Double.doubleToRawLongBits(actual.x()));
        assertEquals(Double.doubleToRawLongBits(expected.y()), Double.doubleToRawLongBits(actual.y()));
        assertEquals(Double.doubleToRawLongBits(expected.z()), Double.doubleToRawLongBits(actual.z()));
    }
}
