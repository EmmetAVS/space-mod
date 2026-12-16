package spacemod.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static spacemod.flight.FlightFixtures.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.Vector3;

/**
 * R5, bit for bit, on a path with a coast, a prograde burn, a second coast, and a burn with
 * turning thrust that runs dry after 120 s.
 */
class FlightPredictionTest {
    private static final Propulsion ENGINE = new Propulsion(5000, 200000, 4000);
    private static final FlightState ANCHOR = anchor(leo(), 12000);
    private static final Burn FIRST = burn(100_000_000, 220_000_000, Y);
    private static final Burn SECOND = new Burn(900_000_000, 1_400_000_000, 1.0,
            new Vector3(0, -0.6, 0.8), new Vector3(0.004, 0.001, -0.002));
    private static final long EXHAUSTED = 1_020_000_000;

    private static FlightPath fresh() {
        return path(EARTH, ENGINE, ANCHOR, FIRST, SECOND);
    }

    private static List<Long> sampleTimes() {
        List<Long> times = new ArrayList<>(List.of(0L, 1L, 99_999_999L, 100_000_000L, 100_000_001L,
                219_999_999L, 220_000_000L, 220_000_001L, 899_999_999L, 900_000_000L, 900_000_001L,
                EXHAUSTED - 1, EXHAUSTED, EXHAUSTED + 1, 1_399_999_999L, 1_400_000_000L,
                1_400_000_001L, 2_000_000_000L));
        Random random = new Random(5);
        for (int i = 0; i < 300; i++) {
            times.add((long) (random.nextDouble() * 1_600_000_000L));
        }
        return times;
    }

    private static void assertSame(FlightResult expected, FlightResult actual) {
        assertEquals(expected, actual);
        assertSameState(success(expected).state(), success(actual).state());
    }

    @Test
    void thePathDoesWhatItSays() {
        FlightPath path = fresh();
        assertTrue(success(path.at(150_000_000)).thrusting());
        assertTrue(!success(path.at(500_000_000)).thrusting());
        assertTrue(success(path.at(EXHAUSTED - 1)).thrusting());
        assertTrue(!success(path.at(EXHAUSTED + 1)).thrusting());
        assertEquals(EXHAUSTED, path.propellantExhaustedAt().orElseThrow());
        assertTrue(success(path.at(2_000_000_000L)).state().state().position().isFinite());
    }

    @Test
    void aBurnThatRunsDryCoastsOn() {
        FlightPath path = fresh();
        FlightState dry = success(path.at(EXHAUSTED)).state();
        assertBits(0.0, dry.propellant(), "propellant at exhaustion");
        for (long after : new long[] {1_000_000L, 200_000_000L, 380_000_000L}) {
            PropagationResult.Success coast = (PropagationResult.Success) new KeplerPropagator()
                    .propagate(dry.state(), EARTH, after / 1e6);
            FlightResult.Success result = success(path.at(EXHAUSTED + after));
            assertNear(coast.state(), result.state().state(), 1e-5, 1e-8);
            assertTrue(result.accuracyGuaranteed());
        }
    }

    @Test
    void tickByTickFlightEqualsOneShotPrediction() {
        FlightPath flight = fresh();
        for (long t = 0; t <= 1_600_000_000L; t += 50_000) {
            FlightResult live = flight.at(t);
            if (t % 7_350_000 == 0 || t == EXHAUSTED) {
                assertSame(fresh().at(t), live);
            }
        }
    }

    @Test
    void queryOrderDoesNotMatter() {
        List<Long> times = sampleTimes();
        FlightPath shared = fresh();
        List<Long> shuffled = new ArrayList<>(times);
        Collections.shuffle(shuffled, new Random(11));
        for (long t : shuffled) {
            assertSame(fresh().at(t), shared.at(t));
        }
        times.sort(Collections.reverseOrder());
        for (long t : times) {
            assertSame(fresh().at(t), shared.at(t));
        }
    }

    @Test
    void concurrentQueriesAgree() throws Exception {
        FlightPath shared = fresh();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Void>> work = new ArrayList<>();
            for (int thread = 0; thread < 4; thread++) {
                List<Long> times = sampleTimes();
                Collections.shuffle(times, new Random(thread));
                work.add(() -> {
                    for (long t : times) {
                        assertSame(fresh().at(t), shared.at(t));
                    }
                    return null;
                });
            }
            for (Future<Void> done : pool.invokeAll(work)) {
                done.get();
            }
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void theFutureDoesNotMatter() {
        long[] cuts = {50_000_000, 160_000_000, 220_000_000, 500_000_000, 900_000_000,
            950_000_000, EXHAUSTED, 1_200_000_000, 1_400_000_000};
        for (long cut : cuts) {
            List<Burn> truncated = new ArrayList<>();
            List<Burn> openEnded = new ArrayList<>();
            for (Burn b : List.of(FIRST, SECOND)) {
                if (b.start() < cut) {
                    truncated.add(new Burn(b.start(), Math.min(b.end(), cut), b.throttle(),
                            b.direction(), b.angularVelocity()));
                    openEnded.add(b.end() < cut ? b : new Burn(b.start(), Long.MAX_VALUE,
                            b.throttle(), b.direction(), b.angularVelocity()));
                }
            }
            FlightPath planned = fresh();
            for (List<Burn> burns : List.of(truncated, openEnded)) {
                FlightPath other = new FlightPath(EARTH, ENGINE, ANCHOR, burns);
                for (long t : sampleTimes()) {
                    if (t < cut) {
                        assertSame(planned.at(t), other.at(t));
                    }
                }
                assertSameState(success(planned.at(cut)).state(), success(other.at(cut)).state());
            }
        }
    }

    @Test
    void reanchoringAtABoundaryDoesNotMatter() {
        FlightPath path = fresh();
        for (long b : new long[] {0, 100_000_000, 220_000_000, 900_000_000, 1_400_000_000}) {
            FlightState anchor = success(path.at(b)).state();
            List<Burn> rest = List.of(FIRST, SECOND).stream().filter(x -> x.start() >= b).toList();
            FlightPath again = new FlightPath(EARTH, ENGINE, anchor, rest);
            for (long t : sampleTimes()) {
                if (t >= b) {
                    FlightResult.Success expected = success(path.at(t));
                    FlightResult.Success actual = success(again.at(t));
                    assertSameState(expected.state(), actual.state());
                    assertEquals(expected.thrusting(), actual.thrusting());
                }
            }
        }
    }

    @Test
    void failuresDoNotDependOnQueryHistory() {
        FlightState rest = anchor(state(7e6, 0, 0, 0, 0, 0), 12000);
        FlightPath warm = path(EARTH, ENGINE, rest, burn(0, 5_000_000, X), SECOND);
        for (long t : new long[] {1_500_000_000L, 1_000_000L, 5_000_000L, 6_000_000L, 1L}) {
            FlightResult cold = path(EARTH, ENGINE, rest, burn(0, 5_000_000, X), SECOND).at(t);
            FlightResult result = warm.at(t);
            if (cold instanceof FlightResult.Failure failure) {
                assertEquals(failure.reason(), failure(result).reason());
            } else {
                assertSame(cold, result);
            }
        }
    }
}
