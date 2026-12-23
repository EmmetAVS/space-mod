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
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Trajectory;

/**
 * Acceptance item 13, R5 and R6 "outside the smooth range" and R10.10. {@code Z}, the first instant
 * closer to the centre than half the radius, is found from {@code at} alone. Before it everything is
 * exact; from it on every report is true but changes may be left out.
 */
@Timeout(900)
final class DeepPathTest {
    private static final double HALF_RADIUS = K.R_EARTH / 2;
    private static final double SURFACE = K.R_EARTH + 5;
    private static final long HOUR = 3600 * K.S;
    private static final StateVector SIDEWAYS = K.sv(K.R_EARTH + 200_000, 0, 0, 0, 4000, 0);

    static PoweredTrajectory poweredThrough() {
        return new PoweredTrajectory(K.CATALOG, K.EARTH, new Propulsion(1000, 30_000, 3000),
            new FlightState(0, K.sv(K.R_EARTH + 200_000, 0, 0, 0, 4500, 0), 300),
            List.of(new Burn(10 * K.S, 30 * K.S, 1, K.v(0, -1, 0), K.v(0, 0, 0))), false);
    }

    /** A path from 200 km up whose periapsis is inside R / 2, and how long it is searched. */
    record Deep(String name, Trajectory t, long span, boolean mustComplete) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Deep> paths() {
        return Stream.of(
            new Deep("sideways at 4 km/s", K.coast(K.EARTH, 0, SIDEWAYS), K.DAY, true),
            new Deep("near-radial drop", K.coast(K.EARTH, 0, K.sv(K.R_EARTH + 200_000, 0, 0, 0, 100, 0)), HOUR,
                false),
            new Deep("powered", poweredThrough(), HOUR, false));
    }

    private static long firstDeep(Trajectory t) {
        long lo = 0;
        long hi = K.S;
        while (K.state(t, hi).position().norm() >= HALF_RADIUS) {
            lo = hi;
            hi += K.S;
            assertTrue(hi < HOUR, "suite setup: never comes within R / 2");
        }
        while (hi - lo > 1) {
            long m = lo + (hi - lo) / 2;
            if (K.state(t, m).position().norm() >= HALF_RADIUS) {
                lo = m;
            } else {
                hi = m;
            }
        }
        for (long i = 0; i < hi; i += K.S) {
            assertTrue(K.ok(t, i).accuracyGuaranteed(), "suite setup: accuracy at " + i);
        }
        return hi;
    }

    /** Every reported instant is a true change of side, in order, within what was searched. */
    private static void truthful(LongToDoubleFunction d, double threshold, EventSearch.Crossings c, long from) {
        assertEquals(d.applyAsDouble(from) <= threshold, c.insideAtStart(), "insideAtStart at " + from);
        long previous = from;
        for (long t : c.instants()) {
            assertTrue(t > previous && t <= c.completeThrough(), "order: " + t + " after " + previous);
            assertTrue((d.applyAsDouble(t) <= threshold) != (d.applyAsDouble(t - 1) <= threshold),
                "no change of side at " + t);
            previous = t;
        }
    }

    private static List<Long> before(long z, List<Long> instants) {
        return instants.stream().filter(t -> t < z).toList();
    }

    @ParameterizedTest
    @MethodSource("paths")
    void atmosphereEntryAndSurfaceContactAreExact(Deep path) {
        long z = firstDeep(path.t());
        Subject a = K.object(1, path.t());
        Subject earth = K.centre(K.EARTH);
        LongToDoubleFunction d = Ref.d(a, earth);
        for (double threshold : new double[] {K.ATMOSPHERE, SURFACE}) {
            List<Long> truth = Ref.pieces(d, threshold, 0, z - 1, K.S);
            assertEquals(1, truth.size(), "suite setup: " + truth);
            EventSearch search = path.mustComplete() ? new EventSearch(K.CATALOG) : K.search();
            EventSearch.Crossings got = search.crossings(a, earth, threshold, 0, path.span());
            if (path.mustComplete()) {
                assertEquals(EventSearch.End.COMPLETE, got.end(), "within the default limits");
                assertEquals(path.span(), got.completeThrough());
            }
            assertTrue(got.completeThrough() >= z - 1, "searched only through " + got.completeThrough());
            assertEquals(got, (path.mustComplete() ? new EventSearch(K.CATALOG) : K.search())
                .crossings(a, earth, threshold, 0, path.span()), "same arguments, same answer");
            truthful(d, threshold, got, 0);
            assertEquals(truth, before(z, got.instants()), "before Z = " + z);
            long at = truth.get(0);
            assertEquals(Ref.brute(d, threshold, at - 2000, at + 2000),
                got.instants().stream().filter(t -> t > at - 2000 && t <= at + 2000).toList());
        }
    }

    @ParameterizedTest
    @MethodSource("paths")
    void splittingKeepsEverythingBeforeZ(Deep path) {
        long z = firstDeep(path.t());
        Subject a = K.object(1, path.t());
        Subject earth = K.centre(K.EARTH);
        LongToDoubleFunction d = Ref.d(a, earth);
        long span = 2 * z;
        Random random = new Random(13);
        for (double threshold : new double[] {K.ATMOSPHERE, SURFACE, 5e6}) {
            List<Long> truth = Ref.pieces(d, threshold, 0, z - 1, K.S);
            long at = truth.get(0);
            for (long cut : new long[] {at - 1, at, at + 1, z - 1, z, z + 1, 1 + (long) (random.nextDouble() * z)}) {
                EventSearch.Crossings first = K.search().crossings(a, earth, threshold, 0, cut);
                truthful(d, threshold, first, 0);
                List<Long> parts = new ArrayList<>(first.instants());
                if (first.completeThrough() == cut) {
                    EventSearch.Crossings second = K.search().crossings(a, earth, threshold, cut, span);
                    truthful(d, threshold, second, cut);
                    parts.addAll(second.instants());
                }
                assertEquals(truth, before(z, parts), "split at " + cut);
            }
        }
    }

    /** Thresholds crossed only after Z, and searches that begin there: nothing false is reported. */
    @ParameterizedTest
    @MethodSource("paths")
    void afterZEveryReportIsTrue(Deep path) {
        long z = firstDeep(path.t());
        Subject a = K.object(1, path.t());
        Subject earth = K.centre(K.EARTH);
        LongToDoubleFunction d = Ref.d(a, earth);
        for (double threshold : new double[] {1e6, 2e6, HALF_RADIUS - 1, K.ATMOSPHERE}) {
            for (long from : new long[] {0, z, z + 5 * K.S}) {
                long to = from + HOUR / 2;
                EventSearch.Crossings got = K.search().crossings(a, earth, threshold, from, to);
                assertTrue(got.end() == EventSearch.End.COMPLETE || got.end() == EventSearch.End.WORK_LIMIT,
                    "end " + got.end());
                truthful(d, threshold, got, from);
                assertEquals(got, K.search().crossings(a, earth, threshold, from, to));
            }
        }
    }

    @ParameterizedTest
    @MethodSource("paths")
    void extremaAreAtLeastAsGoodAsAnythingBeforeZ(Deep path) {
        long z = firstDeep(path.t());
        Subject a = K.object(1, path.t());
        Subject earth = K.centre(K.EARTH);
        LongToDoubleFunction d = Ref.d(a, earth);
        long to = z + HOUR / 4;
        double min = d.applyAsDouble(z - 1);
        double max = d.applyAsDouble(0);
        for (Ref.Point p : Ref.breakpoints(d, 0, z - 1, K.S)) {
            min = Math.min(min, p.d());
            max = Math.max(max, p.d());
        }
        for (boolean minimum : new boolean[] {true, false}) {
            EventSearch.Extremum got = K.search().extremum(a, earth, minimum, 0, to, 1e-3);
            assertTrue(got.end() == EventSearch.End.COMPLETE || got.end() == EventSearch.End.WORK_LIMIT);
            assertTrue(got.effectiveTolerance() >= 1e-3);
            if (got.completeThrough() < z) {
                assertEquals(EventSearch.End.WORK_LIMIT, got.end());
                continue;
            }
            Event e = got.event().orElseThrow();
            assertEquals(d.applyAsDouble(e.instant()), e.value());
            if (minimum) {
                assertTrue(e.value() <= min + got.effectiveTolerance(), e.value() + " vs " + min);
            } else {
                assertTrue(e.value() >= max - got.effectiveTolerance(), e.value() + " vs " + max);
            }
            assertEquals(got, K.search().extremum(a, earth, minimum, 0, to, 1e-3));
        }
    }

    private static boolean crossing(Event e) {
        return switch (e.kind()) {
            case ATMOSPHERE_ENTRY, ATMOSPHERE_EXIT, SURFACE_CONTACT, RANGE_ENTRY, RANGE_EXIT, IMPACT_CANDIDATE -> true;
            default -> false;
        };
    }

    /** One craft that goes through the Earth and one that does not, watched against it and each other. */
    @Test
    void theScheduleBeforeAndAfterZ() {
        World world = new World();
        World.Obj through = World.Obj.coast(1, K.EARTH, 0, SIDEWAYS, 3);
        World.Obj other = World.Obj.coast(2, K.EARTH, 0, K.elements(K.MU_EARTH, 7e6, 0.01, 3.0, 0, 0, 0), 5);
        world.put(through);
        world.put(other);
        EventSchedule.Watch pairs = new EventSchedule.Watch(null, 4e6);
        EventSchedule.Watch near = new EventSchedule.Watch(K.EARTH, 4.5e6);
        world.watches.add(pairs);
        world.watches.add(near);
        long z = firstDeep(through.t());
        long end = 3 * HOUR;
        assertTrue(world.initial(0).isEmpty(), "suite setup: " + world.initial(0));

        // Exact: everything before Z, and everything that does not involve the craft that goes deep.
        var expected = world.expected(0, z - 1);
        World rest = new World();
        rest.put(other);
        rest.watches.addAll(world.watches);
        rest.expected(z - 1, end).forEach((key, list) ->
            expected.computeIfAbsent(key, k -> new ArrayList<>()).addAll(list));
        assertTrue(expected.keySet().stream().anyMatch(k -> k.kind() == EventKind.ATMOSPHERE_ENTRY
            && k.subjects().get(0).equals(through.name())), "suite setup");
        assertTrue(expected.keySet().stream().anyMatch(k -> k.kind() == EventKind.SURFACE_CONTACT), "suite setup");

        Random random = new Random(19);
        List<Event> fixedInOne = null;
        for (int pattern = 0; pattern < 3; pattern++) {
            World.Run run = new World.Run(0);
            world.addAll(run.schedule);
            if (pattern == 0) {
                run.to(end);
            } else {
                long at = 0;
                while (at < end) {
                    long step = pattern == 1 ? end / 40 : 1 + (long) (random.nextDouble() * 120 * K.S);
                    at = Math.min(end, at + step);
                    run.to(at);
                    run.checkHorizon();
                }
            }
            run.assertNoEventTwice();
            assertEquals(Long.MAX_VALUE, run.schedule.predictableUntil(through.id()), "no end is introduced");

            List<Event> exact = new ArrayList<>();
            List<Event> apsidesAfter = new ArrayList<>();
            for (Event e : run.delivered) {
                if (e.kind() == EventKind.SEARCH_LIMIT) {
                    continue;
                }
                boolean deep = e.subjects().contains(through.name());
                assertTrue(e.kind() != EventKind.PREDICTION_END, e.toString());
                if (!deep || e.instant() < z) {
                    exact.add(e);
                } else if (crossing(e)) {
                    assertTrue(e.instant() <= end);
                    String second = e.subjects().get(1);
                    Subject a = K.object(1, through.t());
                    Subject b = second.equals(other.name()) ? K.object(2, other.t()) : K.centre(second);
                    boolean inside = Ref.distance(a, b, e.instant()) <= e.parameter();
                    boolean earlier = Ref.distance(a, b, e.instant() - 1) <= e.parameter();
                    assertTrue(inside != earlier, "no change of side: " + e);
                    assertEquals(e.kind() != EventKind.ATMOSPHERE_EXIT && e.kind() != EventKind.RANGE_EXIT,
                        inside, "kind against side: " + e);
                } else {
                    apsidesAfter.add(e);
                }
            }
            World.assertMatches(expected, exact);

            // Apsides are not crossings: they are all still required.
            Kep k = new Kep(SIDEWAYS, K.MU_EARTH);
            List<Long> times = new ArrayList<>();
            for (double x : k.periapsides(0, end / 1e6)) {
                times.add(Math.round(x));
            }
            for (double x : k.apoapsides(0, end / 1e6)) {
                times.add(Math.round(x));
            }
            times.removeIf(t -> t < z || t > end);
            times.sort(Long::compare);
            assertEquals(times.size(), apsidesAfter.size(), "apsides after Z: " + apsidesAfter);
            for (int i = 0; i < times.size(); i++) {
                assertEquals((double) times.get(i), (double) apsidesAfter.get(i).instant(), 10);
            }

            List<Event> fixed = run.delivered.stream()
                .filter(e -> e.kind() != EventKind.SEARCH_LIMIT)
                .filter(e -> !e.subjects().contains(through.name()) || e.instant() < z || !crossing(e)).toList();
            if (fixedInOne == null) {
                fixedInOne = fixed;
            } else {
                assertEquals(fixedInOne, fixed, "pattern " + pattern);
            }
        }
    }
}
