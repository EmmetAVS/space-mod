package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseClock;
import spacemod.trajectory.Bound;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * Paths that go on through a body (CORE-07 acceptance item 13): computed positions jitter more than
 * their bounds allow only deep inside, after the surface has been crossed. {@code Z}, the first
 * instant outside the smooth range, is found here from {@code at} alone.
 */
class PathThroughBodyTest {
    private static final BodyCatalog CATALOG = Orbits.CATALOG;
    private static final long S = Orbits.S;
    private static final long DAY = Orbits.DAY;
    private static final double R = Orbits.R_EARTH;
    private static final double TOP = R + CATALOG.body(BodyCatalog.EARTH).atmosphereLimit();
    private static final Subject EARTH = Subject.body(CATALOG, BodyCatalog.EARTH);
    private static final EventSearch SEARCH = new EventSearch(CATALOG);

    /** 200 km above the Earth, moving sideways at the given speed. */
    private static StateVector from200km(double speed) {
        return new StateVector(new Vector3(R + 200e3, 0, 0), new Vector3(0, speed, 0));
    }

    /** Periapsis about 0.16 R. */
    private static Trajectory drop() {
        return Orbits.coast(from200km(4000), 0);
    }

    /** Periapsis about a hundred metres from the centre. */
    private static Trajectory nearRadialDrop() {
        return Orbits.coast(from200km(50), 0);
    }

    /** Falls as {@link #drop} does, with a burn against the motion that steepens the fall. */
    private static Trajectory poweredDrop() {
        return new PoweredTrajectory(CATALOG, BodyCatalog.EARTH, new Propulsion(5000, 200_000, 3400),
                new FlightState(0, from200km(5000), 8000),
                List.of(new Burn(20 * S, 100 * S, 1.0, new Vector3(0, -1, 0), Vector3.ZERO)), false);
    }

    private static double distance(Trajectory t, long at) {
        return Reference.distance(CATALOG, t, EARTH.trajectory(), at);
    }

    /** The first instant at which the craft is closer to the centre than half the radius. */
    private static long firstOutside(Trajectory t) {
        long inside = 0;
        long outside = S;
        while (distance(t, outside) >= R / 2) {
            inside = outside;
            outside += S;
        }
        while (outside - inside > 1) {
            long mid = inside + (outside - inside) / 2;
            if (distance(t, mid) >= R / 2) {
                inside = mid;
            } else {
                outside = mid;
            }
        }
        return outside;
    }

    private static boolean changesSide(Trajectory t, double threshold, long at) {
        return (distance(t, at - 1) <= threshold) != (distance(t, at) <= threshold);
    }

    private static void checkPath(String name, Trajectory path, long span) {
        Subject craft = Subject.object(Orbits.id(1), path);
        long z = firstOutside(path);
        for (double threshold : new double[] {TOP, R}) {
            EventSearch.Crossings early =
                    SEARCH.crossings(craft, EARTH, threshold, 0, z - 1);
            assertEquals(EventSearch.End.COMPLETE, early.end(), name);
            Reference.checkAgainstEvaluation(CATALOG, path, EARTH.trajectory(), threshold, 0,
                    z - 1, early, 2_000, S / 4);
            assertEquals(1, early.instants().size(), name + ": entry before " + z);

            EventSearch.Crossings all = SEARCH.crossings(craft, EARTH, threshold, 0, span);
            assertEquals(EventSearch.End.COMPLETE, all.end(), name);
            assertEquals(span, all.completeThrough(), name);
            assertEquals(early.instants(),
                    all.instants().stream().filter(t -> t < z).toList(), name);
            for (long t : all.instants()) {
                assertTrue(changesSide(path, threshold, t), name + ": no change of side at " + t);
            }
            System.out.println(name + " to " + span / S + " s, threshold " + threshold + ": "
                    + all.instants().size() + " instants, " + all.evaluations() + " evaluations");
        }
        // R6: nothing before Z is farther than the reported farthest, or nearer than the nearest.
        EventSearch.Extremum farthest = SEARCH.extremum(craft, EARTH, false, 0, span, 1.0);
        EventSearch.Extremum nearest = SEARCH.extremum(craft, EARTH, true, 0, span, 1.0);
        assertEquals(EventSearch.End.COMPLETE, nearest.end(), name);
        for (long t = 0; t < z; t += S / 8) {
            double d = distance(path, t);
            assertTrue(d <= farthest.event().orElseThrow().value() + farthest.effectiveTolerance(),
                    name + " farthest at " + t);
            assertTrue(d >= nearest.event().orElseThrow().value() - nearest.effectiveTolerance(),
                    name + " nearest at " + t);
        }
    }

    @Test
    void aCoastThroughTheEarthIsCompleteForADayWithinTheDefaultLimits() {
        checkPath("drop", drop(), DAY);
    }

    @Test
    void aNearRadialDropKeepsEverythingBeforeZ() {
        checkPath("near-radial drop", nearRadialDrop(), 3600 * S);
    }

    @Test
    void aPoweredPathThroughTheEarthKeepsEverythingBeforeZ() {
        checkPath("powered drop", poweredDrop(), 3600 * S);
    }

    /** B1 holds outside the smooth range too: sampled densely where the craft passes the centre. */
    @Test
    void theShellsHoldWhereTheCraftPassesTheCentre() {
        for (Trajectory path : new Trajectory[] {drop(), nearRadialDrop(), poweredDrop()}) {
            long best = 0;
            for (long t = 0; t < 3600 * S; t += S / 4) {
                if (distance(path, t) < distance(path, best)) {
                    best = t;
                }
            }
            for (long step : new long[] {1_000, 10}) {
                for (long t = best - 500 * step; t <= best + 500 * step; t += step) {
                    if (distance(path, t) < distance(path, best)) {
                        best = t;
                    }
                }
            }
            for (long half : new long[] {1, 50, 10_000, 200_000}) {
                long from = best - half;
                long to = Math.min(best + half, path.segment(from).end());
                Optional<Bound> bound = path.bound(from, to);
                if (bound.isEmpty()) {
                    continue;
                }
                for (long t = from; t <= to; t += Math.max(1, (to - from) / 2000)) {
                    double d = distance(path, t);
                    assertTrue(d >= bound.get().minDistance() && d <= bound.get().maxDistance(),
                            "B1 at " + t + ": " + d + " outside " + bound.get());
                }
            }
        }
    }

    @Test
    void theScheduleDeliversEntryThenContactForAFallingCraft() {
        Trajectory path = drop();
        long z = firstOutside(path);
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule =
                new EventSchedule(CATALOG, clock, EventSchedule.Settings.defaults());
        schedule.add(Orbits.id(1), new EventSchedule.Registration(path, 5));
        List<EventKind> beforeZ = new ArrayList<>();
        while (clock.micros() < 4 * 3600 * S) {
            for (Event event : schedule.advance(4 * 3600 * S).events()) {
                double d = distance(path, event.instant());
                switch (event.kind()) {
                    case ATMOSPHERE_ENTRY, SURFACE_CONTACT ->
                            assertTrue(d <= event.parameter(), event.toString());
                    case ATMOSPHERE_EXIT -> assertTrue(d > event.parameter(), event.toString());
                    default -> { }
                }
                if (event.instant() < z && event.kind() != EventKind.APOAPSIS) {
                    beforeZ.add(event.kind());
                }
            }
        }
        assertEquals(List.of(EventKind.ATMOSPHERE_ENTRY, EventKind.SURFACE_CONTACT), beforeZ);
    }

    /**
     * A trajectory whose positions leave the path its bound describes from instant {@code jumpAt}
     * on: the shape of a provider outside the smooth range. The shells stay true (B1).
     */
    private record Jumping(long jumpAt, Vector3 jumpTo, boolean guaranteeLost)
            implements Trajectory {
        @Override
        public long start() {
            return 0;
        }

        @Override
        public Segment segment(long t) {
            return new Segment(0, Long.MAX_VALUE, BodyCatalog.EARTH, Orbits.MU, "test:jumping",
                    true, Segment.Cause.ANCHOR);
        }

        @Override
        public TrajectoryResult at(long t) {
            // 7000 km out, falling at 1 km/s: through 6900 km at t = 100 s.
            StateVector s = t < jumpAt
                    ? new StateVector(new Vector3(7_000e3 - 1e3 * (t / 1e6), 0, 0),
                            new Vector3(-1e3, 0, 0))
                    : new StateVector(jumpTo, Vector3.ZERO);
            return new TrajectoryResult.Success(new AstroState(BodyCatalog.EARTH, t, s),
                    OptionalDouble.empty(), !(guaranteeLost && t >= jumpAt));
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            double low = 7_000e3 - 1e3 * (to / 1e6);
            double high = 7_000e3 - 1e3 * (from / 1e6);
            if (to >= jumpAt) {
                low = Math.min(jumpTo.norm(), 7_000e3 - 1e3 * (jumpAt / 1e6));
                high = Math.max(jumpTo.norm(), high);
            }
            return Optional.of(new Bound(low, high, 0.0, 1e-6));
        }
    }

    /** The fall through {@code 7000 km - 1 km/s × at} is found whatever happens after the jump. */
    private static void assertFallIsFoundBeforeTheJump(Jumping path, long at, long span) {
        double threshold = 7_000e3 - 1e3 * (at / 1e6);
        EventSearch.Crossings found = SEARCH.crossings(Subject.object(Orbits.id(1), path), EARTH,
                threshold, 0, span);
        assertEquals(EventSearch.End.COMPLETE, found.end());
        assertTrue(found.instants().contains(at), "the fall at " + at + ": " + found.instants());
        for (long t : found.instants()) {
            assertTrue(changesSide(path, threshold, t), "no change of side at " + t);
        }
    }

    @Test
    void anIntervalThatMayReachDeepInsideIsNotRuledOutByWhatHappensThere() {
        // The positions jump to a quarter of the radius, where the acceleration bound over a few
        // seconds is still small: a midpoint there, taken at its word, would put the whole span
        // inside the threshold and lose the fall through it.
        assertFallIsFoundBeforeTheJump(
                new Jumping(2 * S, new Vector3(R / 4, 0, 0), false), S, 10 * S);
    }

    @Test
    void anIntervalThatMayLoseTheAccuracyGuaranteeIsNotRuledOutByWhatHappensAfter() {
        // The positions jump far out, away from the centre: only the lost guarantee shows it.
        assertFallIsFoundBeforeTheJump(
                new Jumping(200 * S, new Vector3(5e7, 0, 0), true), 100 * S, 1000 * S);
    }

    /** A bound that puts the craft far away over exactly {@code [lieFrom, lieTo]}. */
    private record LyingOnce(Trajectory inner, long lieFrom, long lieTo) implements Trajectory {
        @Override
        public long start() {
            return inner.start();
        }

        @Override
        public Segment segment(long t) {
            return inner.segment(t);
        }

        @Override
        public TrajectoryResult at(long t) {
            return inner.at(t);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            if (from == lieFrom && to == lieTo) {
                return Optional.of(new Bound(2e7, 2e7, 0.0, 0.0));
            }
            return inner.bound(from, to);
        }
    }

    @Test
    void noInstantIsReportedAgainstASideThatWasOnlyConcluded() {
        Trajectory first = Synthetic.motion(
                Synthetic.linear(new Vector3(1e7, 0, 0), Vector3.ZERO));
        Trajectory second = Synthetic.motion(Synthetic.linear(
                new Vector3(1e7 - 10_000, 1_000, 0), new Vector3(100, 0, 0)));
        long exit = Reference.everyMicrosecond(CATALOG, first, second, 2_000, 115 * S, 120 * S)
                .get(0);
        // The first halving of this span is four microseconds before the exit. The half before it
        // is wrongly ruled outside; the half after it is inside at its start.
        long middle = exit - 4;
        long from = middle - (1L << 20);
        long to = middle + (1L << 20);
        EventSearch.Crossings found = SEARCH.crossings(Subject.object(Orbits.id(1), first),
                Subject.object(Orbits.id(2), new LyingOnce(second, from, middle)), 2_000, from, to);
        assertTrue(found.insideAtStart());
        assertEquals(List.of(exit), found.instants());
    }

    /** A bound that lies, over intervals that hold {@code at} but not {@code unless}. */
    private record Lying(Trajectory inner, long at, long unless) implements Trajectory {
        @Override
        public long start() {
            return inner.start();
        }

        @Override
        public Segment segment(long t) {
            return inner.segment(t);
        }

        @Override
        public TrajectoryResult at(long t) {
            return inner.at(t);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            if (from < at && at <= to && to < unless) {
                return Optional.of(new Bound(2e7, 2e7, 0.0, 0.0));
            }
            return inner.bound(from, to);
        }
    }

    @Test
    void anExitIsStillLabelledAnExitWhenTheEntryBeforeItWasLost() {
        // Two craft with no gravity; the second passes within 2 km of the first for about 35 s.
        Trajectory first = Synthetic.motion(
                Synthetic.linear(new Vector3(1e7, 0, 0), Vector3.ZERO));
        Trajectory second = Synthetic.motion(Synthetic.linear(
                new Vector3(1e7 - 10_000, 1_000, 0), new Vector3(100, 0, 0)));
        List<Long> truth = Reference.everyMicrosecond(CATALOG, first, second, 2_000,
                80 * S, 85 * S);
        truth.addAll(Reference.everyMicrosecond(CATALOG, first, second, 2_000, 115 * S,
                120 * S));
        assertEquals(2, truth.size());

        Trajectory lying = new Lying(second, truth.get(0), truth.get(1));
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule =
                new EventSchedule(CATALOG, clock, EventSchedule.Settings.defaults());
        schedule.add(Orbits.id(1), new EventSchedule.Registration(first, 1));
        schedule.add(Orbits.id(2), new EventSchedule.Registration(lying, 1));
        schedule.watch(new EventSchedule.Watch(null, 2_000));
        List<Event> ranges = schedule.upcoming().stream()
                .filter(e -> e.kind() == EventKind.RANGE_ENTRY || e.kind() == EventKind.RANGE_EXIT)
                .toList();
        assertEquals(1, ranges.size(), "the lie hides the entry: " + ranges);
        assertEquals(EventKind.RANGE_EXIT, ranges.get(0).kind());
        assertEquals(truth.get(1), ranges.get(0).instant());
    }
}
