package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.LongToDoubleFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.trajectory.Trajectory;

/**
 * The ceiling case of R3.4: two low Earth coasts late in a hop, whose computed positions jitter by
 * more than the ceiling on error. The jitter W is measured from {@code at} alone; within W of the
 * threshold a change may be missing or extra, and everywhere else the answer is as exact as ever.
 */
@Timeout(900)
final class CeilingTest {
    private static final double RADIUS = 6.5e6;
    private static final long HALF = 4000;

    private static Subject low() {
        return K.object(1, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, RADIUS, 0, 0.4, 0, 0, 0)));
    }

    /** 500 m higher, so that the two drift apart at under 1 m/s, a micrometre per microsecond. */
    private static Subject higher() {
        return K.object(2, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, RADIUS + 500, 0, 0.4, 0, 0, 0)));
    }

    /** The largest second difference with its three instants in the window. */
    private static double jitter(Trajectory t, long from, long to) {
        double largest = 0;
        for (long i = from + 1; i < to; i++) {
            var p = K.state(t, i).position();
            largest = Math.max(largest,
                K.state(t, i + 1).position().minus(p).minus(p.minus(K.state(t, i - 1).position())).norm());
        }
        return largest;
    }

    private static boolean inCeiling(Trajectory t, long from, long to) {
        for (long i = from + 1; i < to; i++) {
            var p = K.state(t, i).position();
            var second = K.state(t, i + 1).position().minus(p).minus(p.minus(K.state(t, i - 1).position()));
            if (second.norm() > 0x1p-41 * p.norm()) {
                return true;
            }
        }
        return false;
    }

    /** A late instant in the first hop around which both coasts exceed the ceiling. */
    private static long lateInAHop(Subject a, Subject b) {
        for (long day = 26; day < 30; day++) {
            for (long k = 0; k < 40; k++) {
                long t = day * K.DAY + k * 137 * K.S + 11;
                if (inCeiling(a.trajectory(), t - HALF, t + HALF) && inCeiling(b.trajectory(), t - HALF, t + HALF)) {
                    return t;
                }
            }
        }
        throw new AssertionError("suite setup: no instant in the ceiling case");
    }

    /** The two statements of R3.4 under "Crossings", at every microsecond of [from, to]. */
    private static void statements(LongToDoubleFunction d, double threshold, double w, boolean insideAtStart,
                                   List<Long> instants, long from, long to) {
        Set<Long> reported = new HashSet<>(instants);
        boolean side = insideAtStart;
        for (long t = from; t <= to; t++) {
            if (t > from && reported.contains(t)) {
                side = !side;
                double x = d.applyAsDouble(t - 1);
                double y = d.applyAsDouble(t);
                assertTrue(threshold >= Math.min(x, y) - w && threshold <= Math.max(x, y) + w,
                    "reported change at " + t + " away from the threshold");
            }
            double x = d.applyAsDouble(t);
            if (Math.abs(x - threshold) > w) {
                assertEquals(x <= threshold, side, "side at " + t + ", " + (x - threshold) + " m, W = " + w);
            }
        }
        long previous = from;
        for (long t : instants) {
            assertTrue(t > previous && t <= to, "instants in order within (from, to]: " + instants);
            previous = t;
        }
    }

    @Test
    void crossingsHoldUpToTheJitter() {
        Subject a = low();
        Subject b = higher();
        long centre = lateInAHop(a, b);
        long from = centre - HALF;
        long to = centre + HALF;
        double w = jitter(a.trajectory(), from, to) + jitter(b.trajectory(), from, to);
        LongToDoubleFunction d = Ref.d(a, b);
        for (long at : new long[] {centre, centre + 1234, centre - 2001}) {
            double threshold = d.applyAsDouble(at);
            EventSearch.Crossings got = K.search().crossings(a, b, threshold, from, to);
            assertEquals(EventSearch.End.COMPLETE, got.end());
            assertEquals(to, got.completeThrough());
            assertEquals(got, K.search().crossings(a, b, threshold, from, to), "same arguments, same answer");
            assertTrue(!got.instants().isEmpty(), "the crossing is lost");
            statements(d, threshold, w, got.insideAtStart(), got.instants(), from, to);

            // Split, in places that include the thick of the jitter.
            Random random = new Random(5);
            for (long cut : new long[] {at - 3, at, at + 1, from + (long) (random.nextDouble() * (to - from))}) {
                EventSearch.Crossings first = K.search().crossings(a, b, threshold, from, cut);
                EventSearch.Crossings second = K.search().crossings(a, b, threshold, cut, to);
                statements(d, threshold, w, first.insideAtStart(), first.instants(), from, cut);
                statements(d, threshold, w, second.insideAtStart(), second.instants(), cut, to);
            }
        }
    }

    @Test
    void anExcursionBeyondTheJitterIsNeverLost() {
        // An hour around the late instant, searched in one piece.
        Subject a = low();
        Subject b = higher();
        long centre = lateInAHop(a, b);
        long from = centre - 1800 * K.S;
        long to = centre + 1800 * K.S;
        LongToDoubleFunction d = Ref.d(a, b);
        double threshold = d.applyAsDouble(centre);
        EventSearch.Crossings got = K.search().crossings(a, b, threshold, from, to);
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertTrue(!got.instants().isEmpty());
        double w = jitter(a.trajectory(), centre - HALF, centre + HALF)
            + jitter(b.trajectory(), centre - HALF, centre + HALF);
        // The distance grows at under 1 m/s, so every change lies close to the exact crossing.
        for (long t : got.instants()) {
            assertTrue(Math.abs(t - centre) <= 100, "change at " + t + ", crossing near " + centre);
        }
        statements(d, threshold, w, got.insideAtStart(), got.instants(), centre - HALF, centre + HALF);
        assertEquals(d.applyAsDouble(to) <= threshold, got.insideAtStart() ^ (got.instants().size() % 2 == 1));
    }

    @Test
    void fastCrossingsLateInHopsAreAllFound() {
        // Seventy days of an orbit that dips into the atmosphere: hop ends and beyond.
        Subject a = K.object(1, K.coast(K.EARTH, 0, ScheduleTest.low()));
        Subject earth = K.centre(K.EARTH);
        for (long day : new long[] {29, 59}) {
            long from = day * K.DAY;
            long to = from + 2 * K.DAY;
            EventSearch.Crossings got = K.search().crossings(a, earth, K.ATMOSPHERE, from, to);
            assertEquals(EventSearch.End.COMPLETE, got.end());
            List<Long> expected = Ref.pieces(Ref.d(a, earth), K.ATMOSPHERE, from, to, 30 * K.S);
            assertTrue(expected.size() >= 40, "suite setup: " + expected.size());
            assertEquals(expected.size(), got.instants().size());
            for (int i = 0; i < expected.size(); i++) {
                // At hundreds of metres a second the jitter is less than a microsecond of motion.
                assertEquals((double) expected.get(i), (double) got.instants().get(i), 1.0);
            }
        }
    }

    @Test
    void extremaAllowTheJitter() {
        Subject a = low();
        Subject b = higher();
        long centre = lateInAHop(a, b);
        long from = centre - HALF;
        long to = centre + HALF;
        double w = jitter(a.trajectory(), from, to) + jitter(b.trajectory(), from, to);
        LongToDoubleFunction d = Ref.d(a, b);
        double min = Double.POSITIVE_INFINITY;
        double max = 0;
        for (long t = from; t <= to; t++) {
            min = Math.min(min, d.applyAsDouble(t));
            max = Math.max(max, d.applyAsDouble(t));
        }
        for (boolean minimum : new boolean[] {true, false}) {
            EventSearch.Extremum got = K.search().extremum(a, b, minimum, from, to, 0);
            assertEquals(EventSearch.End.COMPLETE, got.end());
            Event e = got.event().orElseThrow();
            assertEquals(d.applyAsDouble(e.instant()), e.value());
            double best = minimum ? min : max;
            assertTrue(Math.abs(e.value() - best) <= got.effectiveTolerance() + w,
                e.value() + " vs " + best + " tolerance " + got.effectiveTolerance() + " W " + w);
        }
    }

    @Test
    void theScheduleHoldsUpToTheJitterHoweverItIsStepped() {
        Subject a = low();
        Subject b = higher();
        long centre = lateInAHop(a, b);
        long now = centre - HALF;
        long to = centre + HALF;
        double w = jitter(a.trajectory(), now, to) + jitter(b.trajectory(), now, to);
        LongToDoubleFunction d = Ref.d(a, b);
        double threshold = d.applyAsDouble(centre);
        Random random = new Random(31);
        for (int pattern = 0; pattern < 3; pattern++) {
            World.Run run = new World.Run(now);
            run.schedule.watch(new EventSchedule.Watch(null, threshold));
            run.schedule.add(K.uuid(1), new EventSchedule.Registration(a.trajectory(), 1));
            run.schedule.add(K.uuid(2), new EventSchedule.Registration(b.trajectory(), 1));
            if (pattern > 0) {
                long at = now;
                while (at < to) {
                    at = Math.min(to, at + 1 + random.nextInt(pattern == 1 ? 7 : 900));
                    run.to(at);
                }
            } else {
                run.to(to);
            }
            run.assertNoEventTwice();
            List<Event> range = run.delivered.stream()
                .filter(e -> e.kind() == EventKind.RANGE_ENTRY || e.kind() == EventKind.RANGE_EXIT).toList();
            assertTrue(!range.isEmpty(), "the crossing is lost");
            boolean insideAtStart = d.applyAsDouble(now) <= threshold;
            // Entries and exits need not alternate here; only the count of changes gives the side.
            statements(d, threshold, w, insideAtStart,
                new ArrayList<>(range.stream().filter(e -> !e.initial()).map(Event::instant).toList()), now, to);
        }
    }
}
