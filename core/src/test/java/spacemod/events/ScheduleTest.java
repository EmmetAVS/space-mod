package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.events.EventSchedule.Registration;
import spacemod.events.EventSchedule.Watch;
import spacemod.events.Synthetic.Counting;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseClock;
import spacemod.trajectory.Bound;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** The schedule: order, delivery, the clock, invalidation, limits and restarts. */
class ScheduleTest {
    private static final BodyCatalog CATALOG = Orbits.CATALOG;
    private static final long S = Orbits.S;
    private static final long DAY = Orbits.DAY;
    private static final UUID A = Orbits.id(1);
    private static final UUID B = Orbits.id(2);
    private static final UUID C = Orbits.id(3);
    private static final UUID D = Orbits.id(4);
    private static final UUID E = Orbits.id(5);
    private static final UUID F = Orbits.id(6);

    private static EventSchedule.Settings settings(long horizon, long limit) {
        return new EventSchedule.Settings(horizon, new EventSearch.Limits(limit));
    }

    /** A falling craft: 400 km up with a sideways speed far below orbital. */
    private static Trajectory falling() {
        double r = Orbits.R_EARTH + 400e3;
        return Orbits.coast(new StateVector(new Vector3(r, 0, 0), new Vector3(0, 3000, 0)), 0);
    }

    /** A craft in a low orbit with a burn, then exhaustion. */
    private static Trajectory powered() {
        double r = Orbits.R_EARTH + 300e3;
        StateVector s = new StateVector(new Vector3(r, 0, 0),
                new Vector3(0, Math.sqrt(Orbits.MU / r), 0));
        return new PoweredTrajectory(CATALOG, BodyCatalog.EARTH,
                new Propulsion(5000, 200_000, 3400), new FlightState(0, s, 8000),
                List.of(new Burn(1000 * S, 1060 * S, 0.5, new Vector3(0, 1, 0), Vector3.ZERO),
                        new Burn(2000 * S, 2200 * S, 1.0, new Vector3(0, 1, 0), Vector3.ZERO)),
                false);
    }

    /** A motion that changes model at one instant. */
    private record ModelChange(Synthetic.Motion inner, long at) implements Trajectory {
        public long start() {
            return inner.start();
        }

        public Segment segment(long t) {
            if (t < inner.start()) {
                throw new IllegalArgumentException("before start");
            }
            return t < at
                    ? new Segment(inner.start(), at, BodyCatalog.EARTH, 0.0, "test:a", true,
                            Segment.Cause.ANCHOR)
                    : new Segment(at, Long.MAX_VALUE, BodyCatalog.EARTH, 0.0, "test:b", true,
                            Segment.Cause.MODEL_CHANGE);
        }

        public TrajectoryResult at(long t) {
            return inner.at(t);
        }

        public Optional<Bound> bound(long from, long to) {
            if (to > segment(from).end()) {
                throw new IllegalArgumentException("outside the segment");
            }
            return inner.bound(from, to);
        }
    }

    private static EventSchedule full(UniverseClock clock, EventSchedule.Settings settings) {
        EventSchedule schedule = new EventSchedule(CATALOG, clock, settings);
        schedule.add(A, new Registration(Orbits.s3(), 10));
        schedule.add(B, new Registration(Orbits.s1First(), 200));
        schedule.add(C, new Registration(Orbits.s1Second(), 200));
        schedule.add(D, new Registration(falling(), 10));
        schedule.add(E, new Registration(powered(), 5));
        schedule.watch(new Watch(null, 2000));
        schedule.watch(new Watch(BodyCatalog.MOON, 5e8));
        return schedule;
    }

    /** Advances to {@code end} in the steps asked for and gathers every delivery. */
    private static List<Event> run(EventSchedule schedule, UniverseClock clock, long end,
            Random random, long maxStep) {
        List<Event> all = new ArrayList<>();
        while (clock.micros() < end) {
            long remaining = end - clock.micros();
            long step = random == null ? remaining
                    : Math.min(remaining, 1 + random.nextLong(maxStep));
            long before = clock.micros();
            EventSchedule.Delivery d = schedule.advance(before + step);
            assertEquals(clock.micros(), d.reached());
            assertTrue(d.reached() <= before + step);
            for (Event e : schedule.upcoming()) {
                assertTrue(e.instant() >= clock.micros(),
                        "an undelivered event is behind the clock: " + e);
            }
            for (Event e : d.events()) {
                assertEquals(d.reached(), e.instant());
            }
            for (int i = 1; i < d.events().size(); i++) {
                assertTrue(Event.ORDER.compare(d.events().get(i - 1), d.events().get(i)) <= 0);
            }
            if (d.reached() == before) {
                assertFalse(d.events().isEmpty(), "reached == now must deliver an event");
            }
            all.addAll(d.events());
        }
        return all;
    }

    private static List<String> summary(List<Event> events) {
        return events.stream().map(e -> e.instant() + " " + e.kind() + " " + e.subjects() + " "
                + e.parameter() + " " + e.initial()).collect(Collectors.toList());
    }

    @Test
    void everyKindOfR10p2IsDeliveredInOrderAndOnlyOnce() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = full(clock, EventSchedule.Settings.defaults());
        // Initial notices and the schedule so far are in order.
        List<Event> known = schedule.upcoming();
        for (int i = 1; i < known.size(); i++) {
            assertTrue(Event.ORDER.compare(known.get(i - 1), known.get(i)) <= 0);
        }
        List<Event> events = run(schedule, clock, DAY, null, 0);
        Set<EventKind> kinds = EnumSet.noneOf(EventKind.class);
        events.forEach(e -> kinds.add(e.kind()));
        for (EventKind kind : new EventKind[] {EventKind.BURN_START, EventKind.BURN_END,
                EventKind.PROPELLANT_EXHAUSTED, EventKind.PERIAPSIS, EventKind.APOAPSIS,
                EventKind.ATMOSPHERE_ENTRY, EventKind.ATMOSPHERE_EXIT, EventKind.SURFACE_CONTACT,
                EventKind.RANGE_ENTRY, EventKind.RANGE_EXIT}) {
            assertTrue(kinds.contains(kind), "missing " + kind + " in " + kinds);
        }
        assertFalse(kinds.contains(EventKind.NEAREST));
        assertFalse(kinds.contains(EventKind.FARTHEST));
        assertFalse(kinds.contains(EventKind.CLOSEST_APPROACH));
        // One order overall, and no event twice.
        for (int i = 1; i < events.size(); i++) {
            assertTrue(events.get(i - 1).instant() <= events.get(i).instant());
        }
        Set<EventId> ids = new HashSet<>();
        for (Event e : events) {
            assertTrue(ids.add(e.id()), "delivered twice: " + e);
            assertEquals(e.subjects().size(), e.states().size());
        }
        // The three burns' instants are exact.
        List<Event> structural = events.stream().filter(e -> e.subjects().equals(
                List.of(E.toString())) && e.kind().ordinal() <= EventKind.PROPELLANT_EXHAUSTED.ordinal())
                .toList();
        assertEquals(1000 * S, structural.get(0).instant());
        assertEquals(EventKind.BURN_START, structural.get(0).kind());
        assertEquals(1060 * S, structural.get(1).instant());
        assertEquals(EventKind.BURN_END, structural.get(1).kind());
    }

    @Test
    void theTieBreakOfEventOrderIsKindThenSubjectsThenParameter() {
        List<String> two = List.of(A.toString(), B.toString());
        Event late = new Event(EventKind.RANGE_EXIT, 5, two, 1.0, 0, List.of(), false);
        Event early = new Event(EventKind.RANGE_ENTRY, 5, two, 1.0, 0, List.of(), false);
        Event other = new Event(EventKind.RANGE_ENTRY, 5, List.of(A.toString(), C.toString()),
                1.0, 0, List.of(), false);
        Event wider = new Event(EventKind.RANGE_ENTRY, 5, two, 2.0, 0, List.of(), false);
        Event first = new Event(EventKind.SEGMENT_CHANGE, 5, List.of(F.toString()), 0, 0,
                List.of(), false);
        Event earlier = new Event(EventKind.PREDICTION_END, 4, List.of(F.toString()), 0, 0,
                List.of(), false);
        List<Event> sorted = new ArrayList<>(List.of(late, wider, other, early, first, earlier));
        sorted.sort(Event.ORDER);
        assertEquals(List.of(earlier, first, early, wider, other, late), sorted);
    }

    @Test
    void oneAdvanceAndThousandRandomStepsDeliverTheSame() {
        UniverseClock one = new UniverseClock();
        List<Event> whole = run(full(one, EventSchedule.Settings.defaults()), one, DAY, null, 0);
        UniverseClock many = new UniverseClock();
        EventSchedule schedule = full(many, EventSchedule.Settings.defaults());
        List<Event> parts = run(schedule, many, DAY, new Random(17), 2 * DAY / 1000);
        assertEquals(summary(whole), summary(parts));
        assertTrue(whole.size() > 100);
    }

    @Test
    void aYearInOneRequestNeverPassesAnUndeliveredEvent() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        schedule.add(A, new Registration(Orbits.s3(), 10));
        schedule.add(B, new Registration(Orbits.s1First(), 200));
        schedule.watch(new Watch(null, 1e6));
        long year = 365 * DAY;
        long previous = 0;
        int count = 0;
        Set<EventId> ids = new HashSet<>();
        while (clock.micros() < year) {
            EventSchedule.Delivery d = schedule.advance(year);
            assertTrue(d.reached() >= previous);
            assertEquals(clock.micros(), d.reached());
            previous = d.reached();
            for (Event e : d.events()) {
                assertEquals(d.reached(), e.instant());
                assertTrue(ids.add(e.id()));
                count++;
            }
            if (!schedule.upcoming().isEmpty()) {
                assertTrue(schedule.upcoming().get(0).instant() >= clock.micros());
            }
        }
        assertEquals(year, clock.micros());
        assertTrue(count > 10_000, "events in a year: " + count);
    }

    @Test
    void replaceDiscardsTheObjectsEventsAndNothingElse() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = full(clock, EventSchedule.Settings.defaults());
        List<Event> before = schedule.upcoming();
        long revision = schedule.revision(B);
        Event ofB = before.stream().filter(e -> e.subjects().contains(B.toString())).findFirst()
                .orElseThrow();
        Event ofOthers = before.stream().filter(e -> !e.subjects().contains(B.toString()))
                .findFirst().orElseThrow();
        assertTrue(schedule.isCurrent(ofB));
        schedule.replace(B, new Registration(Orbits.coast(Orbits.circular(700e3, 20, 1), 0), 200));
        assertEquals(revision + 1, schedule.revision(B));
        assertFalse(schedule.isCurrent(ofB));
        assertTrue(schedule.isCurrent(ofOthers));
        List<Event> after = schedule.upcoming();
        // Nothing of the old B is left, and the events of the others are those they were.
        for (Event e : after) {
            if (e.subjects().contains(B.toString())) {
                for (SubjectState s : e.states()) {
                    assertTrue(s.revision() == 0 || s.revision() == revision + 1);
                }
                assertNotEquals(ofB.id(), e.id());
            }
        }
        List<String> others = summary(before.stream()
                .filter(e -> !e.subjects().contains(B.toString())).toList());
        List<String> othersAfter = summary(after.stream()
                .filter(e -> !e.subjects().contains(B.toString())).toList());
        assertEquals(others, othersAfter.subList(0, Math.min(others.size(), othersAfter.size()))
                .stream().filter(others::contains).toList());
        assertTrue(others.stream().allMatch(othersAfter::contains));
        // Remove: the object's events vanish and the registration is gone.
        schedule.remove(B);
        for (Event e : schedule.upcoming()) {
            assertFalse(e.subjects().contains(B.toString()));
        }
        assertThrows(IllegalArgumentException.class, () -> schedule.revision(B));
        assertFalse(schedule.isCurrent(ofB));
    }

    @Test
    void replacingXDoesNotSearchThePairOfYAndZAgain() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        Counting y = new Counting(Orbits.s1First());
        Counting z = new Counting(Orbits.s1Second());
        schedule.add(Orbits.id(10), new Registration(Orbits.coast(Orbits.circular(35_786e3, 0, 0), 0), 5));
        schedule.add(Orbits.id(11), new Registration(y, 200));
        schedule.add(Orbits.id(12), new Registration(z, 200));
        schedule.watch(new Watch(null, 2000));
        long baseY = y.calls.get();
        long baseZ = z.calls.get();
        assertTrue(baseY > 1000, "the pair (Y, Z) is expensive: " + baseY);
        schedule.replace(Orbits.id(10),
                new Registration(Orbits.coast(Orbits.circular(20_000e3, 10, 0), 0), 5));
        long deltaY = y.calls.get() - baseY;
        long deltaZ = z.calls.get() - baseZ;
        assertTrue(deltaY < baseY / 4, "Y was searched again: " + deltaY + " vs " + baseY);
        assertTrue(deltaZ < baseZ / 4, "Z was searched again: " + deltaZ + " vs " + baseZ);
        // Adding an object searches only its own pairs.
        schedule.add(Orbits.id(13),
                new Registration(Orbits.coast(Orbits.circular(25_000e3, 5, 0), 0), 5));
        assertTrue(y.calls.get() - baseY - deltaY < baseY / 4);
    }

    @Test
    void initialNoticesAreDeliveredWithoutMovingTheClock() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        // 50 km up (inside the atmosphere), and a 1 m bounding sphere in the air.
        Trajectory low = Orbits.coast(Orbits.circular(50e3, 0, 0), 0);
        schedule.add(A, new Registration(low, 1));
        Event notice = schedule.upcoming().stream().filter(Event::initial).findFirst()
                .orElseThrow();
        assertEquals(EventKind.ATMOSPHERE_ENTRY, notice.kind());
        assertEquals(0, notice.instant());
        assertTrue(schedule.upcoming().stream().noneMatch(e -> e.kind() == EventKind.SURFACE_CONTACT
                && e.initial()));
        EventSchedule.Delivery d = schedule.advance(10 * S);
        assertEquals(0, d.reached());
        assertEquals(0, clock.micros());
        assertTrue(d.events().stream().anyMatch(Event::initial));
        assertTrue(d.events().stream().allMatch(e -> e.instant() == 0));
        // A pair that is already inside a watch.
        schedule.add(B, new Registration(Orbits.coast(Orbits.circular(50e3, 0, 1e-6), 0), 1));
        schedule.watch(new Watch(null, 10_000));
        List<Event> initial = schedule.upcoming().stream().filter(Event::initial).toList();
        assertTrue(initial.stream().anyMatch(e -> e.kind() == EventKind.RANGE_ENTRY));
        // Replacing makes none new.
        schedule.advance(0);
        schedule.advance(0);
        while (!schedule.upcoming().isEmpty() && schedule.upcoming().get(0).instant() == 0) {
            schedule.advance(0);
        }
        schedule.replace(A, new Registration(Orbits.coast(Orbits.circular(50e3, 0, 0), 0), 1));
        assertTrue(schedule.upcoming().stream().noneMatch(Event::initial));
    }

    @Test
    void aReplaceKeepsAnUndeliveredNoticeAndMakesNoNewOne() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        Trajectory low = Orbits.coast(Orbits.circular(50e3, 0, 0), 0);
        schedule.add(A, new Registration(low, 1));
        assertTrue(schedule.upcoming().stream().anyMatch(Event::initial));
        schedule.replace(A, new Registration(low, 1));
        assertTrue(schedule.upcoming().stream().anyMatch(Event::initial),
                "the undelivered notice is remade from the new record");
        schedule.advance(0);
        schedule.replace(A, new Registration(low, 1));
        assertTrue(schedule.upcoming().stream().noneMatch(Event::initial));
    }

    @Test
    void aCommittedInstantOrAFailureEndsThePrediction() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        long committed = 5 * 3600 * S;
        schedule.add(A, new Registration(Orbits.s3(), 10, committed));
        long failure = 7 * 3600 * S + 3;
        Synthetic.Motion failing = Synthetic.motion(Synthetic.circular(8e6, 1e-3, 0))
                .failingFrom(failure);
        schedule.add(B, new Registration(failing, 10));
        assertEquals(committed, schedule.predictableUntil(A));
        assertEquals(failure, schedule.predictableUntil(B));
        List<Event> events = run(schedule, clock, 8 * 3600 * S, null, 0);
        List<Event> ends = events.stream().filter(e -> e.kind() == EventKind.PREDICTION_END)
                .toList();
        assertEquals(2, ends.size());
        assertEquals(committed, ends.get(0).instant());
        assertEquals(List.of(A.toString()), ends.get(0).subjects());
        assertEquals(failure, ends.get(1).instant());
        // Nothing of A is predicted beyond its end.
        assertTrue(events.stream().filter(e -> e.subjects().contains(A.toString()))
                .allMatch(e -> e.instant() <= committed));
        // And the clock may still go on.
        assertEquals(8 * 3600 * S, clock.micros());
    }

    @Test
    void predictableUntilStopsAtNonWarpEligibleSegmentsAndLostAccuracy() {
        UniverseClock clock = UniverseClock.ofMicros(500 * S);
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        schedule.add(A, new Registration(Orbits.s3(), 10));
        schedule.add(B, new Registration(powered(), 5));
        schedule.add(C, new Registration(Orbits.s3(), 10, 4 * DAY));
        schedule.add(D, new Registration(new spacemod.trajectory.KeplerCoast(CATALOG,
                new spacemod.frames.AstroState(BodyCatalog.EARTH, 0, Orbits.circular(400e3, 0, 0)),
                true), 10));
        assertEquals(Long.MAX_VALUE, schedule.predictableUntil(A));
        assertEquals(500 * S, schedule.predictableUntil(B));
        assertEquals(4 * DAY, schedule.predictableUntil(C));
        assertEquals(0, schedule.predictableUntil(D));
        run(schedule, clock, 3000 * S, null, 0);
        // After its last burn the powered craft's segment is still not warp eligible.
        assertEquals(clock.micros(), schedule.predictableUntil(B));
    }

    @Test
    void aSearchLimitHoldsTheClockAndTheSearchContinues() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock, settings(DAY, 1000));
        Synthetic.Motion a = Synthetic.motion(Synthetic.linear(new Vector3(2e7, 0, 0), Vector3.ZERO));
        Synthetic.Motion b = Synthetic.motion(Synthetic.linear(new Vector3(2e7 + 5000, 0, 0),
                Vector3.ZERO));
        schedule.add(A, new Registration(a, 0));
        schedule.add(B, new Registration(b, 0));
        schedule.watch(new Watch(null, 5000));
        // The pair starts inside the range: its notice comes first, without moving the clock.
        EventSchedule.Delivery notice = schedule.advance(10 * DAY);
        assertEquals(0, notice.reached());
        assertTrue(notice.events().get(0).initial());
        long before = clock.micros();
        EventSchedule.Delivery first = schedule.advance(10 * DAY);
        List<Event> limits = first.events().stream()
                .filter(e -> e.kind() == EventKind.SEARCH_LIMIT).toList();
        assertEquals(1, limits.size(), summary(first.events()).toString());
        assertEquals(first.reached(), limits.get(0).instant());
        assertEquals(5000.0, limits.get(0).parameter());
        assertEquals(clock.micros(), first.reached());
        assertTrue(first.reached() > before);
        assertTrue(first.reached() < 10 * DAY, "the clock stops at the limit");
        // The next advance searches on from there with a fresh limit and may stop again later.
        EventSchedule.Delivery second = schedule.advance(10 * DAY);
        assertTrue(second.reached() > first.reached());
        assertTrue(second.events().stream().allMatch(e -> e.kind() == EventKind.SEARCH_LIMIT));
    }

    @Test
    void aClockMovedBehindTheSchedulesBackMakesEveryCallThrow() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = full(clock, EventSchedule.Settings.defaults());
        run(schedule, clock, 100 * S, null, 0);
        List<Event> before = schedule.upcoming();
        clock.advance(S);
        assertThrows(IllegalStateException.class, schedule::now);
        assertThrows(IllegalStateException.class, schedule::upcoming);
        assertThrows(IllegalStateException.class, schedule::predictedThrough);
        assertThrows(IllegalStateException.class, () -> schedule.advance(200 * S));
        assertThrows(IllegalStateException.class, () -> schedule.remove(A));
        assertThrows(IllegalStateException.class, () -> schedule.revision(A));
        assertThrows(IllegalStateException.class, () -> schedule.watch(new Watch(null, 5)));
        assertEquals(100 * S + S, clock.micros());
        assertFalse(before.isEmpty());
    }

    @Test
    void aRestartedScheduleFindsTheSameLaterEvents() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = full(clock, EventSchedule.Settings.defaults());
        long saved = 3 * 3600 * S + 17;
        run(schedule, clock, saved, null, 0);
        long end = saved + 6 * 3600 * S;
        List<Event> continued = run(schedule, clock, end, null, 0);
        UniverseClock restartedClock = UniverseClock.ofMicros(saved);
        EventSchedule restarted = full(restartedClock, EventSchedule.Settings.defaults());
        List<Event> again = run(restarted, restartedClock, end, null, 0);
        List<String> expected = summary(continued.stream().filter(e -> e.instant() > saved)
                .toList());
        List<String> actual = summary(again.stream().filter(e -> !e.initial() && e.instant() > saved)
                .toList());
        assertEquals(expected, actual);
    }

    @Test
    void theHorizonHoldsAfterEveryChange() {
        long horizon = 6 * 3600 * S;
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock, settings(horizon, 1_000_000));
        assertTrue(schedule.predictedThrough() >= clock.micros() + horizon);
        schedule.add(A, new Registration(Orbits.s3(), 10));
        assertTrue(schedule.predictedThrough() >= clock.micros() + horizon);
        schedule.add(B, new Registration(Orbits.s1First(), 200));
        schedule.watch(new Watch(null, 2000));
        assertTrue(schedule.predictedThrough() >= clock.micros() + horizon);
        schedule.advance(5 * 3600 * S);
        assertTrue(schedule.predictedThrough() >= clock.micros() + horizon);
        schedule.replace(B, new Registration(Orbits.s1Second(), 200));
        assertTrue(schedule.predictedThrough() >= clock.micros() + horizon);
        schedule.unwatch(new Watch(null, 2000));
        schedule.remove(A);
        assertTrue(schedule.predictedThrough() >= clock.micros() + horizon);
        // Every event through the horizon is known: compare with a fresh schedule from now.
        UniverseClock fresh = UniverseClock.ofMicros(clock.micros());
        EventSchedule other = new EventSchedule(CATALOG, fresh, settings(horizon, 1_000_000));
        other.add(B, new Registration(Orbits.s1Second(), 200));
        long through = clock.micros() + horizon;
        List<String> mine = summary(schedule.upcoming().stream().filter(e -> e.instant() <= through
                && !e.initial()).toList());
        List<String> theirs = summary(other.upcoming().stream().filter(e -> e.instant() <= through
                && !e.initial()).toList());
        assertEquals(theirs, mine);
    }

    @Test
    void aStructuralChangeOfModelIsReported() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(CATALOG, clock,
                EventSchedule.Settings.defaults());
        Synthetic.Motion m = Synthetic.motion(Synthetic.circular(1e7, 1e-3, 0));
        schedule.add(F, new Registration(new ModelChange(m, 3600 * S), 1));
        List<Event> events = run(schedule, clock, 2 * 3600 * S, null, 0);
        List<Event> changes = events.stream().filter(e -> e.kind() == EventKind.SEGMENT_CHANGE)
                .toList();
        assertEquals(1, changes.size());
        assertEquals(3600 * S, changes.get(0).instant());
    }

    @Test
    void errorsFollowR11() {
        UniverseClock clock = new UniverseClock();
        assertThrows(NullPointerException.class,
                () -> new EventSchedule(null, clock, EventSchedule.Settings.defaults()));
        assertThrows(NullPointerException.class,
                () -> new EventSchedule(CATALOG, null, EventSchedule.Settings.defaults()));
        assertThrows(NullPointerException.class, () -> new EventSchedule(CATALOG, clock, null));
        assertThrows(IllegalArgumentException.class, () -> settings(0, 1000));
        assertThrows(IllegalArgumentException.class, () -> settings(-5, 1000));
        assertThrows(IllegalArgumentException.class, () -> settings(DAY, 999));
        assertThrows(IllegalArgumentException.class, () -> new Watch(null, -1));
        assertThrows(IllegalArgumentException.class, () -> new Watch(null, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Registration(Orbits.s3(), -1));
        assertThrows(IllegalArgumentException.class,
                () -> new Registration(Orbits.s3(), Double.POSITIVE_INFINITY));
        assertThrows(NullPointerException.class, () -> new Registration(null, 1));
        EventSchedule schedule = new EventSchedule(CATALOG, clock, EventSchedule.Settings.defaults());
        schedule.add(A, new Registration(Orbits.s3(), 10));
        assertThrows(IllegalArgumentException.class,
                () -> schedule.add(A, new Registration(Orbits.s3(), 10)));
        assertThrows(IllegalArgumentException.class,
                () -> schedule.replace(B, new Registration(Orbits.s3(), 10)));
        assertThrows(IllegalArgumentException.class, () -> schedule.remove(B));
        assertThrows(IllegalArgumentException.class, () -> schedule.trajectory(B));
        assertThrows(IllegalArgumentException.class, () -> schedule.revision(B));
        assertThrows(IllegalArgumentException.class, () -> schedule.predictableUntil(B));
        assertThrows(IllegalArgumentException.class,
                () -> schedule.watch(new Watch("spacemod:nowhere", 5)));
        assertThrows(NullPointerException.class, () -> schedule.add(null,
                new Registration(Orbits.s3(), 10)));
        assertThrows(NullPointerException.class, () -> schedule.add(B, null));
        assertThrows(NullPointerException.class, () -> schedule.watch(null));
        assertThrows(NullPointerException.class, () -> schedule.isCurrent(null));
        // A trajectory that starts after now, or a commitment in the past.
        assertThrows(IllegalArgumentException.class, () -> schedule.add(B,
                new Registration(Orbits.coast(Orbits.circular(400e3, 0, 0), 10 * S), 5)));
        run(schedule, clock, 100 * S, null, 0);
        assertThrows(IllegalArgumentException.class, () -> schedule.add(B,
                new Registration(Orbits.s3(), 5, 50 * S)));
        assertThrows(IllegalArgumentException.class, () -> schedule.advance(99 * S));
        assertEquals(100 * S, clock.micros());
        // Searches.
        EventSearch search = new EventSearch(CATALOG);
        Subject a = Subject.object(A, Orbits.s3());
        Subject b = Subject.object(B, Orbits.s1First());
        assertThrows(IllegalArgumentException.class, () -> new EventSearch.Limits(10));
        assertThrows(IllegalArgumentException.class, () -> search.crossings(a, b, -1, 0, 10));
        assertThrows(IllegalArgumentException.class,
                () -> search.crossings(a, b, Double.NaN, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> search.crossings(a, b, 5, 10, 5));
        assertThrows(IllegalArgumentException.class, () -> search.crossings(a, b, 5, -1, 5));
        assertThrows(IllegalArgumentException.class, () -> search.extremum(a, b, true, 0, 10, -1));
        assertThrows(IllegalArgumentException.class, () -> search.extremum(a, b, true, 10, 5, 1));
        assertThrows(IllegalArgumentException.class,
                () -> search.extremum(a, b, true, 0, 10, Double.NaN));
        assertThrows(NullPointerException.class, () -> search.crossings(null, b, 5, 0, 10));
        assertThrows(NullPointerException.class, () -> new EventSearch(null));
        assertThrows(IllegalArgumentException.class,
                () -> Subject.body(CATALOG, "spacemod:nowhere"));
    }

    @Test
    void sortedByTheComparatorTheKnownEventsAreInTimeOrder() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = full(clock, EventSchedule.Settings.defaults());
        List<Event> known = schedule.upcoming();
        List<Event> sorted = known.stream().sorted(Event.ORDER).toList();
        assertEquals(sorted, known);
        assertTrue(known.stream().map(Event::instant).max(Comparator.naturalOrder()).orElse(0L)
                >= 0);
    }
}
