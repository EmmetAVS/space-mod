package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.LongToDoubleFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.flight.Burn;
import spacemod.flight.Propulsion;
import spacemod.flight.FlightState;
import spacemod.orbit.StateVector;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;

/**
 * Exact lists from the shipped providers where their computed positions are hardest: late in a hop,
 * long after a burn, on the rails far from the epoch and on steep falls (R3.4, R5, R6). Everything
 * here is in the smooth range, so nothing is allowed for jitter.
 */
@Timeout(900)
final class LateHopTest {
    private static final double RADIUS = 6.5e6;
    private static final long HALF = 4000;

    private static Subject low() {
        return K.object(1, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, RADIUS, 0, 0.4, 0, 0, 0)));
    }

    /** 500 m higher, so that the two drift apart at under 1 m/s, a micrometre per microsecond. */
    private static Subject higher() {
        return K.object(2, K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, RADIUS + 500, 0, 0.4, 0, 0, 0)));
    }

    private static final long[] CENTRES = {26 * K.DAY + 11, 29 * K.DAY + 137 * K.S + 5, 59 * K.DAY + 3 * K.S + 7};

    private static void assertExact(Subject a, Subject b, double threshold, long from, long to, long... cuts) {
        LongToDoubleFunction d = Ref.d(a, b);
        List<Long> truth = Ref.brute(d, threshold, from, to);
        assertTrue(!truth.isEmpty(), "suite setup: no change of side");
        List<Long> whole = SlowCrossingTest.all(K.search(), a, b, threshold, from, to);
        assertEquals(truth, whole, "threshold " + threshold);
        assertEquals(d.applyAsDouble(from) <= threshold,
            K.search().crossings(a, b, threshold, from, to).insideAtStart());
        for (long cut : cuts) {
            List<Long> parts = new ArrayList<>(SlowCrossingTest.all(K.search(), a, b, threshold, from, cut));
            parts.addAll(SlowCrossingTest.all(K.search(), a, b, threshold, cut, to));
            assertEquals(truth, parts, "split at " + cut);
        }
    }

    @Test
    void slowCrossingsBetweenCoastsLateInHops() {
        Random random = new Random(5);
        for (long centre : CENTRES) {
            Subject a = low();
            Subject b = higher();
            for (long at : new long[] {centre, centre + 1234, centre - 2001}) {
                double threshold = Ref.distance(a, b, at);
                assertExact(a, b, threshold, centre - HALF, centre + HALF, at - 3, at, at + 1,
                    centre - HALF + 1 + random.nextInt(2 * (int) HALF - 1));
            }
        }
    }

    @Test
    void anHourSearchedInOnePiece() {
        Subject a = low();
        Subject b = higher();
        long centre = CENTRES[1];
        LongToDoubleFunction d = Ref.d(a, b);
        double threshold = d.applyAsDouble(centre);
        EventSearch.Crossings got = K.search().crossings(a, b, threshold, centre - 1800 * K.S, centre + 1800 * K.S);
        assertEquals(EventSearch.End.COMPLETE, got.end());
        assertEquals(Ref.brute(d, threshold, centre - HALF, centre + HALF), got.instants());
    }

    @Test
    void fastCrossingsLateInHops() {
        Subject a = K.object(1, K.coast(K.EARTH, 0, ScheduleTest.low()));
        Subject earth = K.centre(K.EARTH);
        for (long day : new long[] {29, 59}) {
            EventSearch.Crossings got = Ref.check(a, earth, K.ATMOSPHERE, day * K.DAY, (day + 2) * K.DAY, 30 * K.S, 500);
            assertTrue(got.instants().size() >= 40, "suite setup: " + got.instants().size());
        }
    }

    /** A subject against the centre of its body, at thresholds it crosses slowly near an apsis. */
    record Apsis(String name, Subject a, String body, long from, long period, long offset, long half) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Apsis> apsides() {
        PoweredTrajectory powered = new PoweredTrajectory(K.CATALOG, K.EARTH, new Propulsion(1000, 3000, 3000),
            new FlightState(1000, K.elements(K.MU_EARTH, 7e6, 0.01, 1, 0.4, 0, 0), 1000),
            List.of(new Burn(1000, 100 * K.S, 1, K.v(0, 1, 0), K.v(0, 0, 0))), false);
        KeplerCoast coast = K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 7e6, 0.01, 0, 0.3, 0.2, 0.1));
        return Stream.of(
            new Apsis("coast on day 29", K.object(3, coast), K.EARTH, 29 * K.DAY, 2 * 3600 * K.S, 1000, 3000),
            new Apsis("long after a burn", K.object(1, powered), K.EARTH, 20 * K.DAY, 3 * 3600 * K.S, 1000,
                3000),
            new Apsis("moon rails after 150 years",
                K.object(2, BodyTrajectories.of(K.CATALOG, K.MOON)), K.EARTH, 150 * 365 * K.DAY, 29 * K.DAY,
                3 * K.S, 3000));
    }

    @ParameterizedTest
    @MethodSource("apsides")
    void slowCrossingsNearAnApsis(Apsis c) {
        Subject body = K.centre(c.body());
        LongToDoubleFunction d = Ref.d(c.a(), body);
        long apsis = -1;
        for (Ref.Point p : Ref.breakpoints(d, c.from(), c.from() + c.period(), c.period() / 200)) {
            // A true turning point of the distance, not the edge of a sampling window.
            if (p.t() > c.from() + K.S && p.t() < c.from() + c.period() - K.S
                && (d.applyAsDouble(p.t() - K.S) - p.d()) * (d.applyAsDouble(p.t() + K.S) - p.d()) > 0) {
                apsis = p.t();
                break;
            }
        }
        assertTrue(apsis >= 0, "suite setup: no apsis");
        long centre = apsis + c.offset();
        double threshold = d.applyAsDouble(centre);
        long changes = Ref.brute(d, threshold, centre - c.half(), centre + c.half()).size();
        // The former 30-day hops made positions jitter here, for many more changes than the crossing itself.
        // Coast (CORE-14 R5) need not jitter.
        assertTrue(changes > 0, "suite setup: no change of side");
        assertExact(c.a(), body, threshold, centre - c.half(), centre + c.half(), centre, centre + 1);
    }

    /** CORE-11's reference cases: a return from lunar distance, a fall to the Moon, day 29 in low orbit. */
    record Fall(String name, String body, long t0, StateVector state) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Fall> falls() {
        return Stream.of(
            new Fall("return from lunar distance", K.EARTH, 372_032_049_091L,
                K.sv(-162686489, -301374050, -164641394, 235.887, 49.847, 27.232)),
            new Fall("fall to the Moon", K.MOON, 1_549_993_978_466L,
                K.sv(71734671.44971739, 75089920.9430781, 359834904.08529806, -39.404231404005685,
                    -33.63943534407223, -153.28877224439154)),
            new Fall("low orbit on day 29", K.EARTH, 2_505_600_000_000L,
                K.sv(6771008.8, 0, 0, 0, 6750, 3650)));
    }

    @ParameterizedTest
    @MethodSource("falls")
    void steepFallsAreExact(Fall f) {
        Subject a = K.object(1, K.coast(f.body(), 0, f.state()));
        Subject body = K.centre(f.body());
        double r = Ref.distance(a, body, f.t0());
        assertTrue(r >= K.CATALOG.body(f.body()).radius() / 2, "suite setup: " + r);
        for (long at : new long[] {f.t0() - 400, f.t0(), f.t0() + 1, f.t0() + 700}) {
            assertExact(a, body, Ref.distance(a, body, at), f.t0() - 1000, f.t0() + 1000, f.t0());
        }
    }

    @Test
    void extremaNeedNoAllowance() {
        Subject a = low();
        Subject b = higher();
        LongToDoubleFunction d = Ref.d(a, b);
        for (long centre : CENTRES) {
            long from = centre - HALF;
            long to = centre + HALF;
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
                assertTrue(Math.abs(e.value() - best) <= got.effectiveTolerance(),
                    e.value() + " vs " + best + " tolerance " + got.effectiveTolerance());
            }
        }
    }

    @Test
    void theScheduleIsExactHoweverItIsStepped() {
        Subject a = low();
        Subject b = higher();
        long centre = CENTRES[1];
        long now = centre - HALF;
        long to = centre + HALF;
        LongToDoubleFunction d = Ref.d(a, b);
        double threshold = d.applyAsDouble(centre);
        List<Long> truth = Ref.brute(d, threshold, now, to);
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
                .filter(e -> !e.initial())
                .filter(e -> e.kind() == EventKind.RANGE_ENTRY || e.kind() == EventKind.RANGE_EXIT).toList();
            assertEquals(truth, range.stream().map(Event::instant).toList(), "pattern " + pattern);
            for (Event e : range) {
                assertEquals(d.applyAsDouble(e.instant()) <= threshold, e.kind() == EventKind.RANGE_ENTRY,
                    e.toString());
            }
        }
    }
}
