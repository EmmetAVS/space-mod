package core06;

import static core06.C.EARTH;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;

/** Acceptance criterion 5: R3 and every bullet of R6 "Exhaustion time". */
class PropellantTest {
    @TestFactory
    Stream<DynamicTest> anchorIsReturnedBitForBit() {
        List<C.Spec> specs = List.of(
            spec(EARTH, 1000, 1000, 3000, 0, a(7e6, 0, 0), a(0, 0, 0), 500),
            spec(EARTH, 1000, 1000, 3000, 42, a(7e6, 0, 0), a(-3000, 0, 0), 500),
            spec(EARTH, 1000, 1000, 3000, 42, a(7e6, -0.0, 0.0), a(-0.0, 7546.1, -0.0), -0.0 + 0.0),
            spec(0, 1000, 1000, 3000, 7, a(-0.0, 0, -0.0), a(-0.0, -0.0, 1.25), 0.1),
            spec(1e-300, 1e-3, 1e30, 1e-8, Long.MAX_VALUE, a(1e300, 1e-310, 3), a(1e200, 2, 3), 1e250),
            spec(5e25, 1e12, 1e-9, 1e9, 3, a(1e-200, 0, 0), a(0, 1e-200, 0), Double.MIN_VALUE),
            spec(EARTH, 1000, 60_000, 4000, 11, a(7e6, 0, 0), a(0, 0, 0), 0.3,
                burn(11, 100 * S, 1, a(0, 1, 0), NONE)),
            spec(EARTH, 1000, 60_000, 4000, 11, a(7e6, 0, 0), a(0, 7546, 0), 12.5,
                burn(12, 100 * S, 1, a(0, 1, 0), a(0, 0, 3))));
        List<DynamicTest> out = new ArrayList<>();
        for (int i = 0; i < specs.size(); i++) {
            C.Spec s = specs.get(i);
            out.add(DynamicTest.dynamicTest("anchor #" + i, () -> {
                FlightResult.Success got = C.ok(s.path(), s.t0());
                C.assertSameState(s.anchor(), got.state(), "R3 at(anchor.time)");
            }));
        }
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> thrustingIffCommandedWithPropellant() {
        return Paths.all().stream().map(n -> DynamicTest.dynamicTest("thrusting " + n.id(), () -> {
            FlightPath path = n.spec().path();
            for (long t : Paths.times(n)) {
                FlightResult.Success got = C.ok(path, t);
                boolean expected = n.spec().burnAt(t) != null && got.state().propellant() > 0;
                assertEquals(expected, got.thrusting(), "R3 thrusting at t=" + t + ", propellant " + got.state().propellant());
            }
        }));
    }

    @TestFactory
    Stream<DynamicTest> propellantIsMonotoneAndConstantWithoutBurnTime() {
        return Paths.all().stream().map(n -> DynamicTest.dynamicTest("propellant " + n.id(), () -> {
            FlightPath path = n.spec().path();
            List<Long> times = Paths.times(n);
            FlightState previous = null;
            for (long t : times) {
                FlightState now = C.ok(path, t).state();
                assertTrue(now.propellant() >= 0, "R3: negative propellant at " + t);
                if (previous != null) {
                    assertTrue(now.propellant() <= previous.propellant(),
                        "R3: propellant increased from " + previous.propellant() + " at " + previous.time()
                            + " to " + now.propellant() + " at " + t);
                    if (!burnTimeBetween(n.spec(), previous.time(), t)) {
                        assertEquals(C.bits(previous.propellant()), C.bits(now.propellant()),
                            "R3: propellant differs between " + previous.time() + " and " + t + " with no burn time between");
                    }
                }
                previous = now;
            }
        }));
    }

    private static boolean burnTimeBetween(C.Spec s, long t1, long t2) {
        for (C.BurnSpec b : s.burns()) {
            if (Math.max(b.start(), t1) < Math.min(b.end(), t2)) {
                return true;
            }
        }
        return false;
    }

    private static void assertExhaustionBullets(C.Spec s) {
        FlightPath path = s.path();
        OptionalLong answer = path.propellantExhaustedAt();
        assertTrue(answer.isPresent(), "expected an exhaustion time for " + s);
        long t = answer.getAsLong();
        if (s.p() == 0) {
            assertEquals(s.t0(), t);
            return;
        }
        assertTrue(t > s.t0(), "propellant is positive at the anchor, T=" + t);
        assertTrue(C.ok(path, t).state().propellant() == 0, "propellant at T=" + t + " must be == 0: " + s);
        assertTrue(C.ok(path, t - 1).state().propellant() > 0, "propellant at T-1=" + (t - 1) + " must be > 0: " + s);
        long b = s.t0();
        for (long boundary : s.boundaries()) {
            if (boundary < t) {
                b = boundary;
            }
        }
        C.BurnSpec burn = s.burnAt(b);
        assertTrue(burn != null, "exhaustion outside any burn: T=" + t + " " + s);
        double pb = C.ok(path, b).state().propellant();
        BigDecimal exact = Hp.bd(pb).multiply(Hp.bd(s.ve())).multiply(BigDecimal.valueOf(1_000_000L))
            .divide(Hp.bd(burn.throttle()).multiply(Hp.bd(s.thrust())), Hp.MC).add(BigDecimal.valueOf(b));
        double error = BigDecimal.valueOf(t).subtract(exact).abs().doubleValue();
        double limit = 1 + 1e-12 * (t - s.t0());
        assertTrue(error <= limit, "R6 exhaustion time " + t + " us is " + error + " us from the exact instant "
            + exact.toPlainString() + " (limit " + limit + "): " + s);
    }

    @TestFactory
    Stream<DynamicTest> randomisedExhaustionTimes() {
        Random rng = new Random(0xF0E1L);
        List<DynamicTest> out = new ArrayList<>();
        for (int n = 0; n < 120; n++) {
            double thrust = 1000 + rng.nextDouble() * 80_000;
            double ve = 800 + rng.nextDouble() * 5000;
            long t0 = n % 3 == 0 ? 0 : (long) (rng.nextDouble() * (n % 3 == 1 ? 1e9 : 8e17));
            List<C.BurnSpec> burns = new ArrayList<>();
            long cursor = t0;
            double canBurn = 0;
            int count = 1 + rng.nextInt(5);
            for (int k = 0; k < count; k++) {
                long start = cursor + (rng.nextInt(3) == 0 ? 0 : 1 + (long) (rng.nextDouble() * 90 * S));
                long length = 1 + (long) (rng.nextDouble() * 120 * S);
                double throttle = 0.05 + 0.95 * rng.nextDouble();
                burns.add(burn(start, start + length, throttle, a(0, 0, 1), NONE));
                canBurn += throttle * thrust / ve * length / 1e6;
                cursor = start + length;
            }
            double p = canBurn * (0.02 + 0.93 * rng.nextDouble());
            C.Spec s = new C.Spec(0, 500 + p, thrust, ve, t0, a(0, 0, 0), a(1, 2, 3), p, burns);
            out.add(DynamicTest.dynamicTest("exhaustion #" + n, () -> assertExhaustionBullets(s)));
        }
        return out.stream();
    }

    @Test
    void multiBurnPathsWithGravity() {
        for (Paths.Named n : Paths.all()) {
            if (n.spec().path().propellantExhaustedAt().isPresent()) {
                assertExhaustionBullets(n.spec());
            }
        }
    }

    @Test
    void zeroPropellantAnchor() {
        for (long t0 : new long[] {0, 17, Long.MAX_VALUE}) {
            assertEquals(OptionalLong.of(t0), spec(0, 1000, 1000, 3000, t0, a(0, 0, 0), a(0, 0, 0), 0).path().propellantExhaustedAt());
        }
        assertEquals(OptionalLong.of(5), spec(EARTH, 1000, 1000, 3000, 5, a(7e6, 0, 0), a(0, 7546, 0), 0,
            burn(100, 200, 1, a(1, 0, 0), NONE)).path().propellantExhaustedAt());
    }

    @Test
    void emptyWhenThePropellantNeverRunsOut() {
        assertFalse(spec(0, 1000, 1000, 3000, 0, a(0, 0, 0), a(0, 0, 0), 500).path().propellantExhaustedAt().isPresent());
        assertFalse(spec(0, 1000, 3000, 3000, 0, a(0, 0, 0), a(0, 0, 0), 500,
            burn(0, 100 * S, 1, a(1, 0, 0), NONE), burn(200 * S, 300 * S, 1, a(1, 0, 0), NONE))
            .path().propellantExhaustedAt().isPresent());
        // Open-ended, but the exact instant (about 1e21 s) is far beyond the range of a long.
        assertFalse(spec(0, 1000, 1e-9, 1e5, 0, a(0, 0, 0), a(0, 0, 0), 1e7,
            burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), NONE)).path().propellantExhaustedAt().isPresent());
    }

    @Test
    void openEndedBurn() {
        assertExhaustionBullets(spec(0, 1000, 3000, 3000, 3, a(0, 0, 0), a(0, 0, 0), 777.25,
            burn(10 * S, Long.MAX_VALUE, 1, a(1, 0, 0), NONE)));
    }

    @Test
    void exhaustionNextToABurnEnd() {
        // 1 kg/s: exactly enough propellant for the whole burn.
        C.Spec exact = spec(0, 1000, 3000, 3000, 0, a(0, 0, 0), a(0, 0, 0), 128,
            burn(0, 128 * S, 1, a(1, 0, 0), NONE), burn(500 * S, 600 * S, 1, a(1, 0, 0), NONE));
        long t = exact.path().propellantExhaustedAt().orElseThrow();
        assertTrue(Math.abs(t - 128 * S) <= 1, "T=" + t);
        assertExhaustionBullets(exact);
    }

    @Test
    void dependsOnlyOnBurnsAndPropellant() {
        C.BurnSpec late = burn(1000 * S, 1500 * S, 1, a(0, 1, 0), NONE);
        C.Spec failing = spec(EARTH, 1000, 3000, 3000, 0, a(7e6, 0, 0), a(0, 0, 0), 200, late);
        C.Spec free = spec(0, 1000, 3000, 3000, 0, a(1, 2, 3), a(4, 5, 6), 200, late);
        FlightPath path = failing.path();
        assertTrue(path.at(1200 * S) instanceof FlightResult.Failure, "suite defect: this path should fail to coast");
        assertExhaustionBullets(free);
        assertEquals(free.path().propellantExhaustedAt(), path.propellantExhaustedAt(),
            "R6: the exhaustion time must be answered even where at would fail");
    }
}
