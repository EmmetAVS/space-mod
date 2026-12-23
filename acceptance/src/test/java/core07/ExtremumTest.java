package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.LongToDoubleFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Trajectory;

/** R6 and acceptance item 1: closest approach and extrema within effectiveTolerance. */
@Timeout(900)
final class ExtremumTest {
    private static double error(Subject s, long from, long to) {
        Bound b = s.trajectory().bound(from, to).orElseThrow();
        return b.error();
    }

    /** The largest error over any part of the window: R3.4's ceiling for a shipped provider. */
    private static double largestError(Subject s, long from, long to) {
        return s.trajectory() instanceof KeplerCoast ? 4096 * K.EPS * maxDistance(s, from, to)
            : error(s, from, to);
    }

    private static double maxDistance(Subject s, long from, long to) {
        return s.trajectory().bound(from, to).orElseThrow().maxDistance();
    }

    /** The largest margin R5 allows for two subjects about the same body over one segment each. */
    static double largestMargin(Subject a, Subject b, long from, long to) {
        return 16 * (largestError(a, from, to) + largestError(b, from, to))
            + 0x1p-40 * Math.max(maxDistance(a, from, to), maxDistance(b, from, to)) + 1e-12;
    }

    /** Runs a search and checks everything R6 says about the result against {@code best}. */
    static Event check(Subject a, Subject b, boolean minimum, long from, long to, double tolerance,
                       double best, EventKind kind) {
        EventSearch.Extremum got = K.search().extremum(a, b, minimum, from, to, tolerance);
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertEquals(to, got.completeThrough());
        assertTrue(got.effectiveTolerance() >= tolerance, "effective " + got.effectiveTolerance());
        assertTrue(got.effectiveTolerance() <= Math.max(tolerance, largestMargin(a, b, from, to)),
            "effective tolerance " + got.effectiveTolerance());
        Event event = got.event().orElseThrow();
        long t = event.instant();
        assertTrue(t >= from && t <= to, "outside the window: " + t);
        double d = Ref.distance(a, b, t);
        assertEquals(d, event.value(), "value is d at the instant");
        assertTrue(got.effectiveTolerance() >= error(a, t, t) + error(b, t, t),
            "margin below the providers' errors");
        if (minimum) {
            assertTrue(d <= best + got.effectiveTolerance(), "found " + d + ", best " + best + " at " + t);
        } else {
            assertTrue(d >= best - got.effectiveTolerance(), "found " + d + ", best " + best + " at " + t);
        }
        assertEquals(kind, event.kind());
        assertEquals(0.0, event.parameter());
        assertFalse(event.initial());
        assertEquals(got.event(), K.search().extremum(a, b, minimum, from, to, tolerance).event(),
            "not deterministic");
        return event;
    }

    /** The best d over every microsecond of each window and over the breakpoints. */
    static double best(Subject a, Subject b, boolean minimum, long from, long to, long step) {
        LongToDoubleFunction d = Ref.d(a, b);
        double best = d.applyAsDouble(from);
        long at = from;
        for (Ref.Point p : Ref.breakpoints(d, from, to, step)) {
            if (minimum ? p.d() < best : p.d() > best) {
                best = p.d();
                at = p.t();
            }
        }
        for (long t = Math.max(from, at - 3000); t <= Math.min(to, at + 3000); t++) {
            best = minimum ? Math.min(best, d.applyAsDouble(t)) : Math.max(best, d.applyAsDouble(t));
        }
        return best;
    }

    record Case(String name, Trajectory a, Trajectory b, long from, long to) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Case> cases() {
        return Stream.of(
            new Case("flyby at 10 km/s, 10 m off", Paths.linear(0, -5e6 + 0.1234, 10, 0, 10_000, 0, 0),
                Paths.still(0, 0, 0), 0, 1000 * K.S),
            new Case("two lines", Paths.linear(0, -2e6, 3e5, 1e5, 1500, -100, 20),
                Paths.linear(0, 2e6, -2e5, 5e4, -1400, 150, -30), 0, 4000 * K.S),
            new Case("circle and point", Paths.circle(7e6, 1.1e-3, 0.3), Paths.still(9e6, 0, 0), 0, K.DAY),
            new Case("two circles", Paths.circle(7e6, 1.1e-3, 0.3), Paths.circle(7.3e6, -9e-4, 2.0), 0,
                K.DAY),
            new Case("crossing orbits", SplitShiftTest.crossingOrbits(0).a(),
                SplitShiftTest.crossingOrbits(0).b(), 0, K.DAY / 2));
    }

    @ParameterizedTest
    @MethodSource("cases")
    void smallestAndLargestDistance(Case c) {
        Subject a = K.object(1, c.a());
        Subject b = K.object(2, c.b());
        for (double tolerance : new double[] {0, 1e-3, 5e4}) {
            check(a, b, true, c.from(), c.to(), tolerance, best(a, b, true, c.from(), c.to(), K.S),
                EventKind.CLOSEST_APPROACH);
            check(a, b, false, c.from(), c.to(), tolerance, best(a, b, false, c.from(), c.to(), K.S),
                EventKind.FARTHEST);
        }
    }

    @Test
    void closedFormExtrema() {
        Subject circle = K.object(1, Paths.circle(7e6, 1.1e-3, 0.3));
        Subject point = K.object(2, Paths.still(9e6, 0, 0));
        check(circle, point, true, 0, K.DAY, 0, 2e6, EventKind.CLOSEST_APPROACH);
        check(circle, point, false, 0, K.DAY, 0, 1.6e7, EventKind.FARTHEST);
        Subject oscillator = K.object(1, new Paths.Harmonic(0, 0, 8e6, 5e6, 8e-4, 0.1));
        check(oscillator, K.centre(K.EARTH), true, 0, K.DAY, 0, 5e6, EventKind.NEAREST);
        check(oscillator, K.centre(K.EARTH), false, 0, K.DAY, 0, 8e6, EventKind.FARTHEST);
    }

    @Test
    void kindSubjectsAndStates() {
        Subject x = K.object(1, Paths.circle(7e6, 1.1e-3, 0.3));
        Subject y = K.object(2, Paths.circle(7.3e6, -9e-4, 2.0));
        Event e = K.search().extremum(y, x, true, 0, K.DAY, 0).event().orElseThrow();
        assertEquals(List.of(x.id(), y.id()), e.subjects(), "two objects are in id order");
        assertEquals(K.ok(x.trajectory(), e.instant()).state(), e.states().get(0).state());
        assertEquals(K.ok(y.trajectory(), e.instant()).state(), e.states().get(1).state());

        Subject moon = K.centre(K.MOON);
        Subject craft = AcrossBodiesTest.moonBound();
        long from = AcrossBodiesTest.ENCOUNTER - K.DAY / 4;
        long to = AcrossBodiesTest.ENCOUNTER + K.DAY / 4;
        Event near = K.search().extremum(moon, craft, true, from, to, 1e-3).event().orElseThrow();
        assertEquals(EventKind.NEAREST, near.kind());
        assertEquals(List.of(craft.id(), K.MOON), near.subjects(), "the object comes before the body");
        assertEquals(ApsidesTest.bodyState(K.MOON, near.instant()), near.states().get(1).state());
        assertEquals(0, near.states().get(1).revision());
        double reference = best(craft, moon, true, from, to, 30 * K.S);
        assertTrue(near.value() <= reference + 1e-2, near.value() + " vs " + reference);
        Event far = K.search().extremum(craft, moon, false, from, to, 1e-3).event().orElseThrow();
        assertEquals(EventKind.FARTHEST, far.kind());
        assertTrue(far.value() >= best(craft, moon, false, from, to, 30 * K.S) - 1e-2);
    }

    @Test
    void theWindowEndsAreCandidates() {
        Subject a = K.object(1, Paths.linear(0, -1000, 0, 0, 100, 0, 0));
        Subject b = K.centre(K.EARTH);
        long from = 20 * K.S + 1;
        long to = 30 * K.S - 1;
        assertEquals(from, K.search().extremum(a, b, true, from, to, 0).event().orElseThrow().instant());
        assertEquals(to, K.search().extremum(a, b, false, from, to, 0).event().orElseThrow().instant());
        assertEquals(2 * K.S, K.search().extremum(a, b, true, K.S, 2 * K.S, 0).event().orElseThrow().instant());
        assertEquals(from, K.search().extremum(a, b, true, from, from, 0).event().orElseThrow().instant());
        assertEquals(10 * K.S, K.search().extremum(a, b, true, 0, 40 * K.S, 0).event().orElseThrow().instant());
        for (int width = 1; width <= 3; width++) {
            assertEquals(10 * K.S, K.search()
                .extremum(a, b, true, 10 * K.S - width, 10 * K.S + 1, 0).event().orElseThrow().instant());
        }
    }

    @Test
    void failureEndsTheWindow() {
        long failAt = 6 * K.S + 1;
        Subject a = K.object(1, new Paths.Failing(Paths.linear(0, -1000, 3, 0, 100, 0, 0), failAt));
        EventSearch.Extremum got = K.search().extremum(a, K.centre(K.EARTH), true, 0, 40 * K.S, 0);
        assertEquals(EventSearch.End.FAILURE, got.end());
        assertEquals(failAt - 1, got.completeThrough());
        assertEquals(failAt - 1, got.event().orElseThrow().instant());
    }
}
