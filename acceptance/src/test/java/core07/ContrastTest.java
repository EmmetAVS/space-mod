package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.Subject;
import spacemod.time.UniverseClock;

/** Acceptance item 12: each named mistake gets a case it fails and a conforming search passes. */
@Timeout(600)
final class ContrastTest {
    /** Sampling once a second. */
    @Test
    void aPassBetweenSamples() {
        Subject a = K.object(1, Paths.linear(0, -5_000_500, 3, 0, 10_000, 0, 0));
        Subject b = K.object(2, Paths.still(0, 0, 0));
        long to = 1000 * K.S;
        List<Long> truth = Ref.pieces(Ref.d(a, b), 20, 0, to, K.S);
        assertEquals(2, truth.size(), "suite setup");
        assertEquals(List.of(), Naive.sampled(a, b, 20, 0, to, K.S), "the naive search misses the pass");
        assertEquals(truth, K.search().crossings(a, b, 20, 0, to).instants());
        // The schedule sweeps the bounding spheres rather than sampling.
        World.Run run = new World.Run(0);
        run.schedule.add(K.uuid(1), new EventSchedule.Registration(a.trajectory(), 12));
        run.schedule.add(K.uuid(2), new EventSchedule.Registration(b.trajectory(), 8));
        List<Event> impacts = run.to(to).stream().filter(e -> e.kind() == EventKind.IMPACT_CANDIDATE).toList();
        assertEquals(List.of(truth.get(0)), impacts.stream().map(Event::instant).toList());
        assertEquals(20.0, impacts.get(0).parameter());
    }

    /** Exclusion with no margin. */
    @Test
    void aSlowCrossingInTheNoise() {
        double distance = 4e8;
        double speed = 1e-3;
        Subject a = K.object(1, new Paths.Noisy(0, new double[] {distance - speed * 10, 0, 0},
            new double[] {speed, 0, 0}, 3e-7));
        Subject b = K.object(2, Paths.still(0, 0, 0));
        long from = 10 * K.S - 2000;
        long to = 10 * K.S + 2000;
        List<Long> truth = Ref.brute(Ref.d(a, b), distance, from, to);
        assertTrue(truth.size() > 20, "suite setup: " + truth.size());
        assertNotEquals(truth, Naive.bisect(a, b, distance, from, to, 0, false),
            "the search without a margin must miss changes");
        assertEquals(truth, Naive.bisect(a, b, distance, from, to, 1e-5, false),
            "suite setup: the same search with a margin is right");
        assertEquals(truth, K.search().crossings(a, b, distance, from, to).instants());
    }

    /** Half-width (b - a) / 2 on odd widths. */
    @Test
    void theFarHalfOfAnOddWidth() {
        // Leaves the range 1000 at exactly 3 us after `from`, moving 1 mm per microsecond.
        Subject a = K.object(1, Paths.linear(0, 1000 - 0.0025 - 5000, 0, 0, 1000, 0, 0));
        Subject b = K.object(2, Paths.still(0, 0, 0));
        double threshold = 1000;
        long from = 5 * K.S;
        long to = from + 3;
        assertEquals(List.of(to), Ref.brute(Ref.d(a, b), threshold, from, to), "suite setup");
        assertEquals(List.of(), Naive.bisect(a, b, threshold, from, to, 1e-9, true),
            "the floored half-width misses it");
        assertEquals(List.of(to), Naive.bisect(a, b, threshold, from, to, 1e-9, false), "suite setup");
        assertEquals(List.of(to), K.search().crossings(a, b, threshold, from, to).instants());
        for (long width : new long[] {3, 5, 7, 9, 1001}) {
            assertEquals(List.of(to), K.search().crossings(a, b, threshold, to - width, to).instants(),
                "width " + width);
        }
    }

    /** A clock allowed past the first event of a step. */
    @Test
    void theFirstEventOfALongStep() {
        Subject a = K.object(1, Paths.linear(0, -5000, 0, 0, 1000, 0, 0));
        World.Run run = new World.Run(0);
        run.schedule.watch(new EventSchedule.Watch(K.EARTH, 1000));
        run.schedule.add(K.uuid(1), new EventSchedule.Registration(a.trajectory(), 1));
        run.step(0);
        long target = 30 * K.S;

        // A naive schedule moves the clock to the target and then reports what it passed.
        UniverseClock naive = UniverseClock.ofMicros(0);
        naive.advance(target);
        List<Long> passed = K.search().crossings(a, K.centre(K.EARTH), 1000, 0, naive.micros()).instants();
        assertEquals(List.of(4 * K.S, 6 * K.S + 1), passed, "suite setup");
        assertTrue(naive.micros() > passed.get(0), "the naive clock is past an undelivered event");

        var delivery = run.schedule.advance(target);
        assertEquals(passed.get(0).longValue(), delivery.reached(), "the clock stops at the first event");
        assertEquals(passed.get(0).longValue(), run.clock.micros());
        assertEquals(List.of(EventKind.RANGE_ENTRY), delivery.events().stream().map(Event::kind).toList());
    }
}
