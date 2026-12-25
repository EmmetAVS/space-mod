package core06;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;

/**
 * R4 and R6 interval by interval on paths with several burns, coasts and an exhaustion: each
 * interval is checked against what at(b) returned for its own starting boundary b.
 */
class MultiIntervalTest {
    @TestFactory
    Stream<DynamicTest> everyInterval() {
        List<DynamicTest> out = new ArrayList<>();
        for (Paths.Named n : Paths.all()) {
            C.Spec s = n.spec();
            List<Long> bounds = s.boundaries();
            for (int i = 0; i < bounds.size(); i++) {
                long b = bounds.get(i);
                long last = i + 1 < bounds.size() ? bounds.get(i + 1) : s.t0() + n.horizon();
                long[] ts = {b + 1, b + (last - b) / 3 + 5, last};
                for (long t : ts) {
                    out.add(DynamicTest.dynamicTest(n.id() + " interval from " + b + " to t=" + t,
                        () -> checkInterval(s, b, t)));
                }
            }
        }
        return out.stream();
    }

    private static void checkInterval(C.Spec s, long b, long t) {
        FlightPath path = s.path();
        FlightState from = C.ok(path, b).state();
        FlightResult.Success got = C.ok(path, t);
        boolean coast = s.burnAt(b) == null || from.propellant() == 0;
        if (!coast) {
            assertTrue(got.accuracyGuaranteed(), "R7: inside the range with margin, accuracyGuaranteed must be true");
            C.assertWithinR6(s, from, got.state(), "interval from " + b + " to " + t);
            return;
        }
        assertTrue(C.bits(from.propellant()) == C.bits(got.state().propellant()), "R3: propellant changed in a coast");
        if (s.mu() > 0) {
            // CORE-14 R5: core's Coast with the state at the boundary as its anchor.
            CoastResult.Success k = (CoastResult.Success) Coast.of(new AstroState("spacemod:any", b, from.state()),
                s.mu()).at(t);
            C.assertSameVector(k.state().state().position(), got.state().state().position(), "R4 position at " + t);
            C.assertSameVector(k.state().state().velocity(), got.state().state().velocity(), "R4 velocity at " + t);
        } else {
            assertLinear(from, got.state());
        }
    }

    static void assertLinear(FlightState from, FlightState got) {
        C.assertSameVector(from.state().velocity(), got.state().velocity(), "R4 velocity, mu = 0");
        double[] r = C.arr(from.state().position());
        double[] v = C.arr(from.state().velocity());
        BigDecimal dt = Hp.seconds(got.time() - from.time());
        BigDecimal[] expected = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            expected[i] = Hp.bd(r[i]).add(Hp.bd(v[i]).multiply(dt));
        }
        double scale = Math.max(C.len(r), Hp.norm(expected).doubleValue());
        double err = Hp.distance(expected, C.arr(got.state().position()));
        double limit = 1e-6 + 1e-14 * scale;
        assertTrue(err <= limit, "R4 (mu = 0) position error " + err + " m > " + limit + " m, from " + from + " to " + got);
    }
}
