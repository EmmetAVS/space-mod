package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static spacemod.flight.FlightFixtures.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R7: the accuracyGuaranteed flag, and failures or finite answers outside the range. */
class OperatingRangeTest {
    private static final long SECOND = 1_000_000L;

    private static boolean flag(double mu, Propulsion propulsion, double p0, StateVector start,
            Vector3 turn, long t) {
        FlightPath path = path(mu, propulsion, anchor(start, p0),
                new Burn(0, Long.MAX_VALUE, 1.0, Y, turn));
        return success(path.at(t)).accuracyGuaranteed();
    }

    private static boolean free(Propulsion propulsion, double p0, StateVector start,
            Vector3 turn, long t) {
        return flag(0, propulsion, p0, start, turn, t);
    }

    private static final StateVector REST = state(0, 0, 0, 0, 0, 0);
    private static final Propulsion SMALL = new Propulsion(1000, 100, 3000);

    @Test
    void wellInside() {
        assertTrue(flag(EARTH, ENGINE, 15000, leo(), Vector3.ZERO, 200 * SECOND));
        assertTrue(free(SMALL, 100, REST, Vector3.ZERO, 1000 * SECOND));
    }

    @Test
    void anchorItselfIsGuaranteed() {
        assertTrue(flag(1.0, new Propulsion(0.1, 1e9, 1), 15000, leo(), Vector3.ZERO, 0));
    }

    @Test
    void duration() {
        assertTrue(free(SMALL, 900, REST, Vector3.ZERO, 21_000 * SECOND));
        assertFalse(free(SMALL, 900, REST, Vector3.ZERO, 7 * 3600 * SECOND));
    }

    @Test
    void exhaustVelocity() {
        assertFalse(free(new Propulsion(1000, 1, 50), 900, REST, Vector3.ZERO, 10 * SECOND));
        assertFalse(free(new Propulsion(1000, 1, 2e5), 900, REST, Vector3.ZERO, 10 * SECOND));
    }

    @Test
    void masses() {
        assertFalse(free(new Propulsion(0.5, 1, 3000), 1, REST, Vector3.ZERO, 10 * SECOND));
        assertFalse(free(new Propulsion(2e9, 1, 3000), 1, REST, Vector3.ZERO, 10 * SECOND));
        assertFalse(free(new Propulsion(10, 1, 3000), 1500, REST, Vector3.ZERO, 10 * SECOND));
        assertFalse(free(new Propulsion(1e8, 1, 3000), 2e9, REST, Vector3.ZERO, 10 * SECOND));
    }

    @Test
    void mu() {
        assertFalse(flag(1e8, SMALL, 100, leo(), Vector3.ZERO, 10 * SECOND));
    }

    @Test
    void turning() {
        assertTrue(free(SMALL, 100, REST, new Vector3(0, 0, 5), 100 * SECOND));
        assertFalse(free(SMALL, 100, REST, new Vector3(0, 0, 20), 10 * SECOND));
        assertFalse(free(SMALL, 100, REST, new Vector3(0, 0, 5), 250 * SECOND));
    }

    @Test
    void acceleration() {
        assertFalse(free(new Propulsion(10, 3300, 3000), 1, REST, Vector3.ZERO, SECOND));
        // Within the limit at ignition and well over it once the tank is empty.
        Propulsion strong = new Propulsion(100, 30000, 3000);
        assertTrue(free(strong, 900, REST, Vector3.ZERO, SECOND));
        assertFalse(free(strong, 900, REST, Vector3.ZERO, 120 * SECOND));
    }

    @Test
    void speedDistanceAndTimeScale() {
        assertFalse(free(SMALL, 100, state(0, 0, 0, 1.2e5, 0, 0), Vector3.ZERO, SECOND));
        assertFalse(free(SMALL, 100, state(2e12, 0, 0, 0, 0, 0), Vector3.ZERO, SECOND));
        assertFalse(flag(EARTH, SMALL, 100, state(1.4e6, 0, 0, 0, 16000, 0), Vector3.ZERO, SECOND));
    }

    @Test
    void aViolationInTheMiddleOfAnIntervalIsSeen() {
        // Starts and ends far from a light body and passes within 5 km of it in between.
        FlightPath path = path(1e9, SMALL, anchor(state(-200000, 5000, 0, 2000, 0, 0), 100),
                burn(0, 200 * SECOND, new Vector3(0, 0, 1)));
        assertTrue(success(path.at(20 * SECOND)).accuracyGuaranteed());
        assertFalse(success(path.at(200 * SECOND)).accuracyGuaranteed());
    }

    @Test
    void oneBadIntervalMarksEverythingAfterIt() {
        FlightPath path = path(0, SMALL, anchor(REST, 100),
                new Burn(0, 10 * SECOND, 1.0, Y, new Vector3(0, 0, 20)),
                burn(20 * SECOND, 30 * SECOND, X));
        assertFalse(success(path.at(15 * SECOND)).accuracyGuaranteed());
        assertFalse(success(path.at(25 * SECOND)).accuracyGuaranteed());
        assertFalse(success(path.at(60 * SECOND)).accuracyGuaranteed());
    }

    @Test
    void coasts() {
        FlightPath free = path(0, SMALL, anchor(state(0, 0, 0, 1, 0, 0), 100));
        assertTrue(success(free.at(30L * 86400 * SECOND)).accuracyGuaranteed());
        assertFalse(success(free.at(30L * 86400 * SECOND + 1)).accuracyGuaranteed());
        FlightPath orbit = path(EARTH, SMALL, anchor(leo(), 100));
        assertTrue(success(orbit.at(86400 * SECOND)).accuracyGuaranteed());
        // CORE-14 R5: a coast about a body has no limit on its length.
        assertTrue(success(orbit.at(40L * 86400 * SECOND)).accuracyGuaranteed());
        assertTrue(success(orbit.at(1L << 62)).accuracyGuaranteed());
    }

    @Test
    void aBurnThatStartsEmptyIsJudgedAsACoast() {
        FlightPath path = path(0, new Propulsion(0.5, 1e9, 5), anchor(REST, 0),
                burn(0, Long.MAX_VALUE, X));
        assertTrue(success(path.at(10 * 86400 * SECOND)).accuracyGuaranteed());
    }

    @Test
    void burnAimedAtTheCentre() {
        FlightPath path = path(EARTH, ENGINE, anchor(state(7e6, 0, 0, 0, 0, 0), 15000),
                burn(0, 2000 * SECOND, new Vector3(-1, 0, 0)));
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            FlightResult result = path.at(2000 * SECOND);
            if (result instanceof FlightResult.Success success) {
                assertFalse(success.accuracyGuaranteed());
                assertTrue(success.state().state().position().isFinite());
                assertTrue(success.state().state().velocity().isFinite());
            }
        });
    }

    @Test
    void anEndlessBurnHitsTheWorkLimit() {
        FlightPath path = path(EARTH, new Propulsion(900, 1e-6, 30000), anchor(leo(), 100),
                burn(0, Long.MAX_VALUE, Y));
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            assertEquals(FlightFailure.WORK_LIMIT, failure(path.at(Long.MAX_VALUE - 1)).reason());
            assertEquals(FlightFailure.WORK_LIMIT, failure(path.at(Long.MAX_VALUE)).reason());
        });
        success(path.at(1000 * SECOND));
    }

    @Test
    void valuesThatOverflowAreNumericalFailures() {
        FlightPath path = path(0, new Propulsion(1e-300, Double.MAX_VALUE, Double.MAX_VALUE),
                anchor(REST, 10), burn(0, 100 * SECOND, X));
        assertEquals(FlightFailure.NUMERICAL_FAILURE, failure(path.at(5 * SECOND)).reason());
    }
}
