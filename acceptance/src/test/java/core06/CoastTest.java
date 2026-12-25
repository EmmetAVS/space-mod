package core06;

import static core06.C.DAY;
import static core06.C.EARTH;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightFailure;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;

/** Acceptance criterion 4 (R4). */
class CoastTest {
    private static PropagationResult kepler(FlightState from, double mu, long t) {
        return new KeplerPropagator().propagate(from.state(), mu, (t - from.time()) / 1e6);
    }

    private static void assertIsCore01(FlightPath path, double mu, long b, long t) {
        FlightState from = C.ok(path, b).state();
        // CORE-14 R5: core's Coast with the state at the boundary as its anchor.
        CoastResult k = Coast.of(new AstroState("spacemod:any", b, from.state()), mu).at(t);
        if (k instanceof CoastResult.Success ks) {
            FlightResult.Success got = C.ok(path, t);
            C.assertSameVector(ks.state().state().position(), got.state().state().position(), "R4 position, b=" + b + " t=" + t);
            C.assertSameVector(ks.state().state().velocity(), got.state().state().velocity(), "R4 velocity, b=" + b + " t=" + t);
            assertTrue(C.bits(from.propellant()) == C.bits(got.state().propellant()), "R3: propellant changed in a coast");
        } else {
            FlightResult.Failure f = C.failure(path, t);
            assertEquals(FlightFailure.COAST_FAILED, f.reason());
            assertNames(f, ((CoastResult.Failure) k).reason().name());
        }
    }

    private static void assertNames(FlightResult.Failure f, String reason) {
        assertTrue(f.message() != null && f.message().contains(reason),
            "R4: message must contain the name of CORE-01's failure reason " + reason + ", was: " + f.message());
    }

    @TestFactory
    Stream<DynamicTest> bitIdenticalFromTheAnchor() {
        record Orbit(String id, double[] r, double[] v) {}
        List<Orbit> orbits = List.of(
            new Orbit("circular", a(7e6, 0, 0), a(0, 7546.053290107542, 0)),
            new Orbit("elliptic-3d", a(-3e6, 4e6, 1.2e7), a(2000.5, -1500.25, 750.125)),
            new Orbit("hyperbolic", a(7e6, 0, 0), a(0, 11931.35787087359, 0)),
            new Orbit("parabolic", a(7e6, 0, 0), a(0, 10671.730905260201, 0)),
            new Orbit("eccentricity-above-10", a(7e6, 0, 0), a(0, 27_000, 0)),
            new Orbit("negative-zero-components", a(7e6, -0.0, 0), a(-0.0, 7600, -0.0)));
        List<DynamicTest> out = new ArrayList<>();
        for (Orbit o : orbits) {
            for (long t0 : new long[] {0L, 1L, 999_999L, 400_000_000_000_000_001L}) {
                for (long dt : new long[] {1L, 50_000L, 1_234_567L, 3600 * S + 1, 40 * DAY + 3}) {
                    out.add(DynamicTest.dynamicTest(o.id + " t0=" + t0 + " dt=" + dt, () -> {
                        C.Spec s = spec(EARTH, 1000, 1000, 3000, t0, o.r, o.v, 500);
                        assertIsCore01(s.path(), EARTH, t0, t0 + dt);
                    }));
                }
            }
        }
        return out.stream();
    }

    /** Zero thrust time: before the first burn begins, the path is CORE-01's trajectory. */
    @Test
    void bitIdenticalBeforeTheFirstBurn() {
        C.Spec s = spec(EARTH, 1000, 30_000, 3000, 5L, a(8e6, 0, 0), a(0, 7058, 100), 500,
            burn(4000 * S, 4010 * S, 1, a(0, 1, 0), NONE));
        for (long t : new long[] {6L, 77_777L, 1999 * S + 13, 3999 * S + 999_999, 4000 * S}) {
            assertIsCore01(s.path(), EARTH, 5L, t);
        }
    }

    @Test
    void bitIdenticalFromTheEndOfABurn() {
        C.Spec s = spec(EARTH, 1000, 30_000, 3000, 0, a(8e6, 0, 0), a(0, 7058, 100), 500,
            burn(10 * S + 1, 30 * S + 3, 1, a(0, 1, 0), a(0, 0, 0.01)));
        for (long dt : new long[] {1L, 49_999L, 612 * S + 5, 90_000 * S}) {
            assertIsCore01(s.path(), EARTH, 30 * S + 3, 30 * S + 3 + dt);
        }
    }

    @Test
    void bitIdenticalBetweenBurns() {
        for (Paths.Named n : Paths.all()) {
            if (n.spec().mu() == 0) {
                continue;
            }
            C.Spec s = n.spec();
            List<Long> bounds = s.boundaries();
            for (int i = 0; i + 1 < bounds.size(); i++) {
                long b = bounds.get(i);
                if (s.burnAt(b) == null) {
                    long next = bounds.get(i + 1);
                    assertIsCore01(s.path(), s.mu(), b, b + (next - b) / 2 + 1);
                    assertIsCore01(s.path(), s.mu(), b, next);
                }
            }
        }
    }

    @Test
    void burnWithNoPropellantIsACoast() {
        C.Spec s = spec(EARTH, 1000, 30_000, 3000, 3L, a(8e6, 0, 0), a(0, 7058, 100), 0,
            burn(3L, 5000 * S, 1, a(0, 1, 0), a(0, 0, 2)));
        for (long t : new long[] {4L, 123_456_789L, 5000 * S}) {
            assertIsCore01(s.path(), EARTH, 3L, t);
            assertTrue(!C.ok(s.path(), t).thrusting());
        }
        assertIsCore01(s.path(), EARTH, 5000 * S, 6000 * S);
    }

    @TestFactory
    Stream<DynamicTest> freeSpaceCoasts() {
        List<DynamicTest> out = new ArrayList<>();
        double[][] rs = {a(0, 0, 0), a(1.5e11, -2e10, 3e9), a(1, 2, 3), a(-7e6, 1e6, 5)};
        double[][] vs = {a(0, 0, 0), a(-29_780.123, 1234.5, -6.25), a(1e-3, 0, 0), a(7600, 0.3, -12)};
        long[] dts = {1L, 50_000L, 86_400 * S + 7, 30 * DAY};
        for (int i = 0; i < rs.length; i++) {
            for (long dt : dts) {
                C.Spec s = spec(0, 1000, 1000, 3000, 17L, rs[i], vs[i], 250);
                out.add(DynamicTest.dynamicTest("mu=0 coast #" + i + " dt=" + dt, () -> {
                    FlightPath path = s.path();
                    MultiIntervalTest.assertLinear(s.anchor(), C.ok(path, 17L + dt).state());
                }));
            }
        }
        out.add(DynamicTest.dynamicTest("mu=0 burn with no propellant is a coast", () -> {
            C.Spec s = spec(0, 1000, 1000, 3000, 0L, rs[3], vs[3], 0, burn(0, 900 * S, 1, a(1, 0, 0), a(0, 0, 3)));
            MultiIntervalTest.assertLinear(s.anchor(), C.ok(s.path(), 899 * S + 1).state());
        }));
        return out.stream();
    }

    @Test
    void radialAnchorFailsToCoast() {
        for (double[] v : new double[][] {a(0, 0, 0), a(1500, 0, 0), a(-1500, 0, 0)}) {
            FlightPath path = spec(EARTH, 1000, 1000, 3000, 9L, a(7e6, 0, 0), v, 500).path();
            C.ok(path, 9L);
            for (long t : new long[] {10L, 100 * S, Long.MAX_VALUE}) {
                FlightResult.Failure f = C.failure(path, t);
                assertEquals(FlightFailure.COAST_FAILED, f.reason());
                assertNames(f, "UNSUPPORTED_RADIAL");
            }
        }
    }

    @Test
    void minimumDistanceFailureIsReported() {
        C.Spec s = spec(EARTH, 1000, 1000, 3000, 0, a(7e6, 0, 0), a(-8000, 0.5, 0), 500);
        PropagationResult k = kepler(s.anchor(), EARTH, 2000 * S);
        assertTrue(k instanceof PropagationResult.Failure, "suite defect: CORE-01 was expected to fail here");
        assertEquals("UNSUPPORTED_MIN_DISTANCE", ((PropagationResult.Failure) k).reason().name());
        FlightResult.Failure f = C.failure(s.path(), 2000 * S);
        assertEquals(FlightFailure.COAST_FAILED, f.reason());
        assertNames(f, "UNSUPPORTED_MIN_DISTANCE");
    }

    @Test
    void failureAtABoundaryPersists() {
        // The coast up to the burn fails, so every later time fails the same way, in and after the burn.
        C.Spec s = spec(EARTH, 1000, 30_000, 3000, 0, a(7e6, 0, 0), a(0, 0, 0), 500,
            burn(1L * S, 20 * S, 1, a(0, 1, 0), NONE), burn(100 * S, 120 * S, 1, a(0, 1, 0), NONE));
        FlightPath path = s.path();
        for (long t : new long[] {S, S + 1, 10 * S, 20 * S, 20 * S + 1, 110 * S, 100_000 * S}) {
            assertEquals(FlightFailure.COAST_FAILED, C.failure(path, t).reason(), "t=" + t);
        }
    }

    @Test
    void failureOfALaterCoastPersists() {
        // The burn leaves the craft moving purely radially; the coast after it fails.
        C.Spec s = spec(EARTH, 1000, 30_000, 3000, 0, a(7e6, 0, 0), a(0, 0, 0), 500,
            burn(0L, 20 * S, 1, a(1, 0, 0), NONE), burn(100 * S, 120 * S, 1, a(0, 1, 0), NONE));
        FlightPath path = s.path();
        C.ok(path, 20 * S);
        FlightResult first = path.at(100 * S);
        if (first instanceof FlightResult.Failure f) {
            assertEquals(FlightFailure.COAST_FAILED, f.reason());
            for (long t : new long[] {100 * S + 1, 110 * S, 120 * S, 5000 * S}) {
                assertEquals(f.reason(), C.failure(path, t).reason(), "t=" + t);
            }
        } else {
            FlightState from = C.ok(path, 20 * S).state();
            assertTrue(kepler(from, EARTH, 100 * S) instanceof PropagationResult.Success,
                "R4: CORE-01 fails from at(b), so at(t) must fail");
            assertIsCore01(path, EARTH, 20 * S, 100 * S);
        }
    }

    @Test
    void ignitionFromRest() {
        C.Spec s = spec(EARTH, 1000, 60_000, 4000, 0, a(7e6, 0, 0), a(0, 0, 0), 2000,
            burn(0L, 300 * S, 1, a(0, 1, 0), NONE));
        FlightResult.Success got = C.ok(s.path(), 90 * S);
        assertTrue(got.thrusting() && got.accuracyGuaranteed());
        C.assertWithinR6(s, s.anchor(), got.state(), "ignition from rest");
    }

    @Test
    void coastFromAnExhaustionStateCanFail() {
        // Radially inward burn from rest, dry after 100 s: the rest of the interval is a coast
        // into the centre, which CORE-01 does not support.
        C.Spec s = spec(EARTH, 1000, 30_000, 3000, 0, a(7e6, 0, 0), a(0, 0, 0), 1000,
            burn(0L, 20_000 * S, 1, a(-1, 0, 0), NONE));
        FlightPath path = s.path();
        C.ok(path, 90 * S);
        FlightResult.Failure f = C.failure(path, 6000 * S);
        assertEquals(FlightFailure.COAST_FAILED, f.reason());
        assertTrue(f.message() != null
            && (f.message().contains("UNSUPPORTED_RADIAL") || f.message().contains("UNSUPPORTED_MIN_DISTANCE")),
            "R4: message must contain CORE-01's failure reason, was: " + f.message());
    }
}
