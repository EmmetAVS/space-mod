package core06;

import static core06.C.DAY;
import static core06.C.EARTH;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;

/** Acceptance criterion 6: the flag rules of R7, and results outside the range. */
class RangeFlagTest {
    /** Outside the range: a Failure, or a finite Success whose flag is false. */
    private static DynamicTest mustBeFalse(String id, C.Spec s, long t) {
        return DynamicTest.dynamicTest("false: " + id, () -> {
            FlightResult result = s.path().at(t);
            if (result instanceof FlightResult.Success ok) {
                C.assertFinite(ok.state());
                assertFalse(ok.accuracyGuaranteed(), "R7: accuracyGuaranteed must be false: " + id + " " + s + " t=" + t);
            } else {
                FlightResult.Failure f = (FlightResult.Failure) result;
                assertTrue(f.reason() != FlightFailure.COAST_FAILED, "no coast is involved in this case: " + f);
            }
        });
    }

    private static DynamicTest mustBeTrue(String id, C.Spec s, long t) {
        return DynamicTest.dynamicTest("true: " + id, () ->
            assertTrue(C.ok(s.path(), t).accuracyGuaranteed(), "R7: accuracyGuaranteed must be true: " + id + " " + s + " t=" + t));
    }

    /** A gentle burn in free space, varied one quantity at a time. */
    private static C.Spec free(double dry, double thrust, double ve, double p, double[] r, double[] v, double[] omega) {
        return spec(0, dry, thrust, ve, 0, r, v, p, burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), omega));
    }

    private static C.Spec mu(double mu, double radius, double speed) {
        return spec(mu, 1000, 1, 3000, 0, a(radius, 0, 0), a(0, speed, 0), 100, burn(0, Long.MAX_VALUE, 1, a(0, 1, 0), NONE));
    }

    @TestFactory
    Stream<DynamicTest> inputAndDurationConditions() {
        List<DynamicTest> out = new ArrayList<>();
        double[] o = a(0, 0, 0);
        out.add(mustBeTrue("baseline", free(1000, 100, 3000, 100, o, o, NONE), 10 * S));
        out.add(mustBeFalse("mu just below 1e9", mu(Math.nextDown(1e9), 1e6, 30), 10 * S));
        out.add(mustBeFalse("mu 1e5", mu(1e5, 1e6, 1), 10 * S));
        out.add(mustBeTrue("mu 1.02e9", mu(1.02e9, 1e6, 32), 10 * S));
        out.add(mustBeFalse("mu just above 2e20", mu(Math.nextUp(2e20), 1.5e11, 36_500), 10 * S));
        out.add(mustBeTrue("mu 1.97e20", mu(1.97e20, 1.5e11, 36_240), 10 * S));
        out.add(mustBeFalse("dry mass just below 1 kg", free(Math.nextDown(1.0), 0.1, 3000, 0.5, o, o, NONE), S));
        out.add(mustBeTrue("dry mass 1.02 kg", free(1.02, 0.1, 3000, 0.5, o, o, NONE), S));
        out.add(mustBeFalse("dry mass just above 1e9", free(Math.nextUp(1e9), 1e6, 3000, 1e6, o, o, NONE), S));
        out.add(mustBeTrue("dry mass 9.8e8", free(9.8e8, 1e6, 3000, 1e6, o, o, NONE), S));
        out.add(mustBeFalse("propellant just above 1e9", free(5e8, 1e6, 3000, Math.nextUp(1e9), o, o, NONE), S));
        out.add(mustBeTrue("propellant 9.8e8", free(5e8, 1e6, 3000, 9.8e8, o, o, NONE), S));
        out.add(mustBeFalse("mass ratio 100.1", free(10, 100, 3000, 991, o, o, NONE), S));
        out.add(mustBeTrue("mass ratio 98", free(10, 100, 3000, 970, o, o, NONE), S));
        out.add(mustBeFalse("exhaust velocity just below 100", free(1000, 1, Math.nextDown(100.0), 100, o, o, NONE), S));
        out.add(mustBeTrue("exhaust velocity 102", free(1000, 1, 102, 100, o, o, NONE), S));
        out.add(mustBeFalse("exhaust velocity just above 1e5", free(1000, 100, Math.nextUp(1e5), 100, o, o, NONE), S));
        out.add(mustBeTrue("exhaust velocity 9.8e4", free(1000, 100, 9.8e4, 100, o, o, NONE), S));
        out.add(mustBeFalse("burn length 6 h + 1 us", free(1000, 1, 30_000, 100, o, o, NONE), 21_600 * S + 1));
        out.add(mustBeTrue("burn length 0.99 * 6 h", free(1000, 1, 30_000, 100, o, o, NONE), 21_384 * S));
        out.add(mustBeFalse("turn rate just above 10", free(1000, 100, 3000, 100, o, o, a(0, 0, Math.nextUp(10.0))), S));
        out.add(mustBeTrue("turn rate 9.8", free(1000, 100, 3000, 100, o, o, a(0, 0, 9.8)), S));
        out.add(mustBeFalse("turn angle 1000 rad + 1e-6", free(1000, 100, 3000, 100, o, o, a(0, 0, 1)), 1000 * S + 1));
        out.add(mustBeTrue("turn angle 980 rad", free(1000, 100, 3000, 100, o, o, a(0, 0, 1)), 980 * S));
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> stateConditions() {
        List<DynamicTest> out = new ArrayList<>();
        double[] o = a(0, 0, 0);
        // More than 1 % outside at the starting boundary.
        out.add(mustBeFalse("distance 1.02e12 at start", free(1000, 100, 3000, 100, a(0, 1.02e12, 0), o, NONE), S));
        out.add(mustBeTrue("distance 0.98e12 at start", free(1000, 100, 3000, 100, a(0, 0.98e12, 0), o, NONE), S));
        out.add(mustBeFalse("speed 102000 at start", free(1000, 100, 3000, 100, o, a(0, 102_000, 0), NONE), S));
        out.add(mustBeTrue("speed 98000 at start", free(1000, 100, 3000, 100, o, a(0, 98_000, 0), NONE), S));
        out.add(mustBeFalse("acceleration 204 at start", free(1000, 224_400, 3000, 100, o, o, NONE), 100_000));
        out.add(mustBeFalse("time scale 98 s at start", mu(EARTH, 1.5643e6, 15_963), S));
        out.add(mustBeTrue("time scale 102 s at start", mu(EARTH, 1.6068e6, 15_750), S));
        // More than 1 % outside only at the last instant up to t.
        C.Spec speeding = spec(0, 1000, 100_000, 3000, 0, o, a(97_000, 0, 0), 4000,
            burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), NONE));
        out.add(mustBeTrue("speed: early in the burn", speeding, 5 * S));
        out.add(DynamicTest.dynamicTest("suite precondition: speed crosses the bound", () ->
            assertTrue(lastInstant(speeding, 115 * S).extremes().maxSpeed > 101_000)));
        out.add(mustBeFalse("speed above 101000 at t", speeding, 115 * S));
        out.add(mustBeTrue("acceleration: early in the burn", spec(0, 1000, 320_000, 3000, 0, o, o, 1000,
            burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), NONE)), 100_000));
        out.add(mustBeFalse("acceleration above 202 at t", spec(0, 1000, 320_000, 3000, 0, o, o, 1000,
            burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), NONE)), 5 * S));
        out.add(mustBeFalse("distance above 1.01e12 at t", spec(0, 1000, 1, 30_000, 0, a(1.0095e12, 0, 0), a(95_000, 0, 0), 100,
            burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), NONE)), 21_000 * S));
        C.Spec falling = spec(EARTH, 1000, 100, 3000, 0, a(1.75e6, 0, 0), a(-2500, 15_090, 0), 100,
            burn(0, Long.MAX_VALUE, 1, a(0, -1, 0), NONE));
        out.add(DynamicTest.dynamicTest("suite precondition: time scale crosses the bound", () -> {
            Hp.Solution end = lastInstant(falling, 100 * S);
            assertTrue(Math.sqrt(Math.pow(Hp.norm(end.r()).doubleValue(), 3) / EARTH) < 99);
        }));
        out.add(mustBeFalse("time scale below 99 s at t", falling, 100 * S));
        return out.stream();
    }

    private static Hp.Solution lastInstant(C.Spec s, long t) {
        return Hp.solve(s.mu(), s.dry(), s.thrust(), s.ve(), s.r(), s.v(), s.p(), s.burns().get(0), t);
    }

    @TestFactory
    Stream<DynamicTest> coastsInFreeSpace() {
        List<DynamicTest> out = new ArrayList<>();
        C.Spec coast = spec(0, 1000, 100, 3000, 0, a(1, 2, 3), a(4, 5, 6), 100);
        out.add(mustBeTrue("mu=0 coast 0.99 * 30 d", coast, 30 * DAY / 100 * 99));
        out.add(mustBeFalse("mu=0 coast 30 d + 1 us", coast, 30 * DAY + 1));
        C.Spec dryBurn = spec(0, 1000, 100, 3000, 0, a(1, 2, 3), a(4, 5, 6), 0, burn(0, Long.MAX_VALUE, 1, a(1, 0, 0), NONE));
        out.add(mustBeTrue("zero-propellant burn of 7 h counts as a coast", dryBurn, 25_200 * S));
        out.add(mustBeFalse("zero-propellant burn of 31 d counts as a coast", dryBurn, 31 * DAY));
        C.Spec lateBurn = spec(0, 1000, 100, 3000, 0, a(1, 2, 3), a(4, 5, 6), 100,
            burn(31 * DAY, 31 * DAY + 100 * S, 1, a(1, 0, 0), NONE));
        out.add(mustBeFalse("an earlier interval outside the range, asked in the burn", lateBurn, 31 * DAY + 10 * S));
        out.add(mustBeFalse("an earlier interval outside the range, asked after the burn", lateBurn, 31 * DAY + 200 * S));
        C.Spec longBurn = spec(0, 1000, 1, 30_000, 0, a(1, 2, 3), a(4, 5, 6), 100,
            burn(0, 25_000 * S, 1, a(1, 0, 0), NONE));
        out.add(mustBeFalse("coast after a burn longer than 6 h", longBurn, 25_100 * S));
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> coastsFollowCore01() {
        record Case(String id, double[] v, long t) {}
        List<Case> cases = List.of(
            new Case("circular, 1 h", a(0, 7546, 0), 3600 * S),
            new Case("circular, 40 d", a(0, 7546, 0), 40 * DAY),
            new Case("e above 10, 1 h", a(0, 30_000, 0), 3600 * S),
            new Case("e = 1.5, 1 h", a(0, 11_931, 0), 3600 * S));
        return cases.stream().map(c -> DynamicTest.dynamicTest("coast flag: " + c.id, () -> {
            C.Spec s = spec(EARTH, 1000, 100, 3000, 0, a(7e6, 0, 0), c.v, 100);
            PropagationResult.Success k = (PropagationResult.Success) new KeplerPropagator()
                .propagate(s.anchor().state(), EARTH, c.t / 1e6);
            assertEquals(k.diagnostics().accuracyGuaranteed(), C.ok(s.path(), c.t).accuracyGuaranteed(),
                "R7: a coast with mu > 0 is inside the range exactly when CORE-01 says so");
        }));
    }

    @Test
    void coastFromAnExhaustionStateOutsideCore01Range() {
        // e is about 9 before the burn and about 15 when the propellant runs out after about 192 s.
        C.Spec s = spec(EARTH, 1000, 100_000, 3000, 0, a(7e6, 0, 0), a(0, 24_000, 0), 6389,
            burn(0, Long.MAX_VALUE, 1, a(0, 1, 0), NONE));
        Hp.Solution atExhaustion = Hp.solve(s.mu(), s.dry(), s.thrust(), s.ve(), s.r(), s.v(), s.p(),
            s.burns().get(0), 191_670_000L);
        double[] r = {atExhaustion.r()[0].doubleValue(), atExhaustion.r()[1].doubleValue(), atExhaustion.r()[2].doubleValue()};
        double[] v = {atExhaustion.v()[0].doubleValue(), atExhaustion.v()[1].doubleValue(), atExhaustion.v()[2].doubleValue()};
        PropagationResult k = new KeplerPropagator().propagate(
            new spacemod.orbit.StateVector(C.vec(r), C.vec(v)), EARTH, 108.33);
        assertFalse(((PropagationResult.Success) k).diagnostics().accuracyGuaranteed(),
            "suite defect: CORE-01 was expected not to guarantee this coast");
        FlightPath path = s.path();
        assertTrue(C.ok(path, 100 * S).accuracyGuaranteed(), "inside the range before exhaustion");
        FlightResult.Success after = C.ok(path, 300 * S);
        assertFalse(after.accuracyGuaranteed(), "R7: CORE-01 does not guarantee the coast from the exhaustion state");
    }

    @Test
    void notRepresentableFreeSpaceCoastIsAFailure() {
        FlightPath path = spec(0, 1000, 100, 3000, 0, a(1e308, 0, 0), a(1e308, 0, 0), 100).path();
        FlightResult.Failure f = C.failure(path, 10 * S);
        assertTrue(f.reason() != FlightFailure.COAST_FAILED, "CORE-01 is not involved when mu = 0");
    }

    @TestFactory
    Stream<DynamicTest> wellOutsideTheRange() {
        double[] o = a(0, 0, 0);
        List<DynamicTest> out = new ArrayList<>();
        out.add(mustBeFalse("huge thrust", free(1, 1e300, 1e300, 1, o, o, NONE), S));
        out.add(mustBeFalse("tiny dry mass", free(1e-300, 1, 1, 1, o, o, NONE), 2 * S));
        out.add(mustBeFalse("huge speed", free(1000, 100, 3000, 100, o, a(1e200, 1e200, 0), NONE), S));
        out.add(mustBeFalse("huge turn rate", free(1000, 100, 3000, 100, o, o, a(1e250, 0, 1e250)), S));
        out.add(mustBeFalse("subnormal thrust, long", free(1000, Double.MIN_VALUE, 1e5, 100, o, o, NONE), 1_000_000 * S));
        out.add(mustBeFalse("huge exhaust velocity", free(1000, 100, Double.MAX_VALUE, 100, o, o, NONE), S));
        out.add(mustBeFalse("tiny exhaust velocity", free(1000, 100, 1e-300, 100, o, o, NONE), S));
        out.add(mustBeFalse("huge mu", mu(1e300, 1e7, 1), S));
        out.add(mustBeFalse("tiny distance", mu(EARTH, 1e-200, 1), S));
        out.add(mustBeFalse("huge distance", mu(EARTH, 1e250, 1), S));
        return out.stream();
    }
}
