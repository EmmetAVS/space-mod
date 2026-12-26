package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongToDoubleFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.EventSearch;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.time.UniverseClock;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;

/** R9 and R10: notices, prediction ends, record-change cost, the work limit and the clock. */
@Timeout(900)
final class ScheduleStateTest {
    private static final long NOW = 100 * K.S;
    private static final double BELOW = K.R_EARTH - 1000;

    private static EventSchedule.Registration reg(Trajectory t, double radius) {
        return new EventSchedule.Registration(t, radius);
    }

    private static List<String> names(List<Event> events) {
        return events.stream()
            .map(e -> e.kind() + " " + e.subjects() + " " + e.parameter() + " " + e.initial()).toList();
    }

    private static List<Event> initial(List<Event> events) {
        return events.stream().filter(Event::initial).toList();
    }

    private static String id(long n) {
        return K.uuid(n).toString();
    }

    @Test
    void conditionsThatAlreadyHoldAreNotified() {
        World.Run run = new World.Run(NOW);
        run.schedule.add(K.uuid(1), reg(Paths.still(BELOW, 0, 0), 5));
        run.checkHorizon();
        assertEquals(List.of("ATMOSPHERE_ENTRY [" + id(1) + ", spacemod:earth] " + K.ATMOSPHERE + " true",
                "SURFACE_CONTACT [" + id(1) + ", spacemod:earth] " + (K.R_EARTH + 5) + " true"),
            names(run.schedule.upcoming()));
        run.schedule.add(K.uuid(2), reg(Paths.still(BELOW, 8, 0), 4));
        run.checkHorizon();
        assertTrue(names(run.schedule.upcoming())
            .contains("IMPACT_CANDIDATE [" + id(1) + ", " + id(2) + "] 9.0 true"));
        EventSchedule.Watch pairs = new EventSchedule.Watch(null, 100);
        EventSchedule.Watch ground = new EventSchedule.Watch(K.EARTH, K.R_EARTH);
        run.schedule.watch(pairs);
        run.schedule.watch(ground);
        run.schedule.watch(pairs);
        run.checkHorizon();
        List<Event> pending = run.schedule.upcoming();
        assertEquals(8, pending.size(), names(pending).toString());
        assertEquals(8, initial(pending).size());
        assertTrue(pending.stream().allMatch(e -> e.instant() == NOW));
        assertTrue(names(pending).contains("RANGE_ENTRY [" + id(1) + ", " + id(2) + "] 100.0 true"));
        assertTrue(names(pending).contains("RANGE_ENTRY [" + id(2) + ", spacemod:earth] " + K.R_EARTH + " true"));

        EventSchedule.Delivery d = run.step(NOW + K.DAY);
        assertEquals(NOW, d.reached(), "pending notices come without moving the clock");
        assertEquals(pending, d.events());
        EventSchedule.Delivery next = run.step(NOW + K.DAY);
        assertEquals(NOW + K.DAY, next.reached());
        assertEquals(List.of(), next.events());
        run.schedule.watch(pairs);
        assertEquals(List.of(), initial(run.schedule.upcoming()), "watching again is idempotent");
        run.assertNoEventTwice();
    }

    @Test
    void noNoticeForConditionsThatDoNotHoldOrForExits() {
        World.Run run = new World.Run(NOW);
        run.schedule.watch(new EventSchedule.Watch(K.EARTH, 100));
        run.schedule.watch(new EventSchedule.Watch(null, 100));
        run.schedule.add(K.uuid(1), reg(Paths.still(3e7, 0, 0), 5));
        run.schedule.add(K.uuid(2), reg(Paths.still(4e7, 0, 0), 5));
        assertEquals(List.of(), run.schedule.upcoming());
        assertEquals(NOW + 7, run.step(NOW + 7).reached());
    }

    @Test
    void replaceRemakesOnlyUndeliveredNotices() {
        World.Run run = new World.Run(NOW);
        run.schedule.add(K.uuid(1), reg(Paths.still(BELOW, 0, 0), 5));
        run.schedule.add(K.uuid(2), reg(Paths.still(BELOW, 8, 0), 4));
        List<String> before = names(run.schedule.upcoming());
        run.schedule.replace(K.uuid(1), reg(Paths.still(BELOW, 0, 0), 5));
        run.checkHorizon();
        List<Event> after = run.schedule.upcoming();
        assertEquals(before, names(after), "notices remade from the new record");
        for (Event e : after) {
            int at = e.subjects().indexOf(id(1));
            if (at >= 0) {
                assertEquals(1, e.states().get(at).revision(), e.toString());
            }
            assertTrue(run.schedule.isCurrent(e));
        }
        assertEquals(after, run.step(NOW + K.S).events());
        run.schedule.replace(K.uuid(1), reg(Paths.still(BELOW, 0, 0), 5));
        run.checkHorizon();
        assertEquals(List.of(), run.schedule.upcoming(), "delivered notices are not made again");

        // A removed object takes its pending notices with it.
        run.schedule.add(K.uuid(3), reg(Paths.still(BELOW, -8, 0), 4));
        assertFalse(run.schedule.upcoming().isEmpty());
        run.schedule.remove(K.uuid(3));
        assertEquals(List.of(), run.schedule.upcoming());
    }

    @Test
    void unwatchStopsAWatch() {
        World.Run run = new World.Run(NOW);
        EventSchedule.Watch pairs = new EventSchedule.Watch(null, 1000);
        EventSchedule.Watch body = new EventSchedule.Watch(K.EARTH, 2e7);
        run.schedule.unwatch(pairs);
        run.schedule.add(K.uuid(1), reg(Paths.linear(0, 3e7, 0, 0, -1000, 0, 0), 5));
        run.schedule.add(K.uuid(2), reg(Paths.still(2.5e7, 100, 0), 5));
        run.schedule.watch(pairs);
        run.schedule.watch(body);
        run.checkHorizon();
        assertTrue(run.schedule.upcoming().stream().anyMatch(e -> e.kind() == EventKind.RANGE_ENTRY));
        run.schedule.unwatch(pairs);
        run.schedule.unwatch(pairs);
        run.checkHorizon();
        assertTrue(run.schedule.upcoming().stream()
            .noneMatch(e -> e.kind() == EventKind.RANGE_ENTRY && e.parameter() == 1000));
        assertTrue(run.schedule.upcoming().stream()
            .anyMatch(e -> e.kind() == EventKind.RANGE_ENTRY && e.parameter() == 2e7));
        run.schedule.unwatch(body);
        List<Event> delivered = run.to(NOW + K.DAY);
        assertTrue(delivered.stream().noneMatch(e -> e.kind() == EventKind.RANGE_ENTRY
            || e.kind() == EventKind.RANGE_EXIT), names(delivered).toString());
    }

    @Test
    void sameInstantEventsComeInKindThenSubjectThenParameterOrder() {
        World.Run run = new World.Run(NOW);
        long at = 200 * K.S;
        // Two objects through the same motion, registered in reverse id order.
        for (long n : new long[] {2, 1}) {
            run.schedule.add(K.uuid(n), reg(new Paths.Segmented(
                Paths.linear(0, 3e7 - 0.5, 0, 0, -1, 0, 0), new long[] {at},
                List.of(Segment.Cause.BURN_START)), 1));
        }
        // Both watches are entered at the same instant as the burns start.
        double d = 3e7 - 0.5 - at / 1e6;
        run.schedule.watch(new EventSchedule.Watch(K.EARTH, d + 2e-7));
        run.schedule.watch(new EventSchedule.Watch(K.EARTH, d));
        run.step(NOW);
        EventSchedule.Delivery delivery = run.step(NOW + K.DAY);
        assertEquals(at, delivery.reached());
        String a = "[" + id(1);
        String b = "[" + id(2);
        assertEquals(List.of("BURN_START " + a + "] 0.0 false", "BURN_START " + b + "] 0.0 false",
                "RANGE_ENTRY " + a + ", spacemod:earth] " + d + " false",
                "RANGE_ENTRY " + a + ", spacemod:earth] " + (d + 2e-7) + " false",
                "RANGE_ENTRY " + b + ", spacemod:earth] " + d + " false",
                "RANGE_ENTRY " + b + ", spacemod:earth] " + (d + 2e-7) + " false"),
            names(delivery.events()));
    }

    // R9

    private static Event end(List<Event> events, long n) {
        List<Event> ends = events.stream()
            .filter(e -> e.kind() == EventKind.PREDICTION_END && e.subjects().equals(List.of(id(n)))).toList();
        assertEquals(1, ends.size(), names(events).toString());
        return ends.get(0);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 999_999, 25_000_000, 25_000_001, 90_000_000_000L})
    void committedUntilEndsPrediction(long ahead) {
        long until = NOW + ahead;
        World.Run run = new World.Run(NOW);
        Trajectory line = Paths.linear(0, 3e7, 0, 0, -1000, 0, 0);
        run.schedule.watch(new EventSchedule.Watch(null, 1000));
        run.schedule.add(K.uuid(2), reg(Paths.still(3e7 - 126_000, 0, 0), 5));
        run.schedule.add(K.uuid(1), new EventSchedule.Registration(line, 5, until));
        assertEquals(until, run.schedule.predictableUntil(K.uuid(1)));
        assertEquals(Long.MAX_VALUE, run.schedule.predictableUntil(K.uuid(2)));
        List<Event> delivered = run.to(Math.max(NOW + K.DAY, until + K.S));
        Event end = end(delivered, 1);
        assertEquals(until, end.instant());
        assertEquals(0.0, end.value());
        assertEquals(1, end.states().size());
        assertEquals(K.ok(line, until).state(), end.states().get(0).state());
        // The range is entered at about 125 s and left at about 127 s.
        long expected = Ref.pieces(Ref.d(K.object(1, line), K.object(2, Paths.still(3e7 - 126_000, 0, 0))),
            1000, NOW, NOW + 200 * K.S, K.S).stream().filter(t -> t <= until).count();
        assertEquals(expected, delivered.stream()
            .filter(e -> e.kind() == EventKind.RANGE_ENTRY || e.kind() == EventKind.RANGE_EXIT).count());
        assertTrue(delivered.stream().noneMatch(e -> e.subjects().contains(id(1)) && e.instant() > until));
    }

    @Test
    void aFailureEndsPrediction() {
        long failAt = 126_000_001;
        World.Run run = new World.Run(NOW);
        Trajectory line = new Paths.Failing(Paths.linear(0, 3e7, 0, 0, -1000, 0, 0), failAt);
        run.schedule.watch(new EventSchedule.Watch(null, 1000));
        run.schedule.add(K.uuid(1), reg(line, 5));
        run.schedule.add(K.uuid(2), reg(Paths.still(3e7 - 126_000, 0, 0), 5));
        assertEquals(failAt, run.schedule.predictableUntil(K.uuid(1)));
        List<Event> delivered = run.to(NOW + K.DAY);
        assertEquals(failAt, end(delivered, 1).instant());
        assertEquals(1, delivered.stream().filter(e -> e.kind() == EventKind.RANGE_ENTRY).count());
        assertEquals(0, delivered.stream().filter(e -> e.kind() == EventKind.RANGE_EXIT).count());

        // Whichever of failure and commitment comes first.
        for (long until : new long[] {failAt - 3, failAt + 3}) {
            World.Run both = new World.Run(NOW);
            both.schedule.add(K.uuid(1), new EventSchedule.Registration(line, 5, until));
            assertEquals(Math.min(until, failAt), both.schedule.predictableUntil(K.uuid(1)));
            assertEquals(Math.min(until, failAt), end(both.to(NOW + K.DAY), 1).instant());
        }
    }

    @Test
    void aFailingCoastEndsPrediction() {
        KeplerCoast coast = FailureLimitTest.falling();
        long failAt = K.firstFailure(coast, 0, 3000 * K.S);
        World.Run run = new World.Run(NOW);
        run.schedule.add(K.uuid(1), reg(coast, 5));
        assertTrue(failAt > NOW);
        List<Event> delivered = run.to(NOW + K.DAY);
        assertEquals(failAt, end(delivered, 1).instant());
        assertEquals(1, delivered.stream().filter(e -> e.kind() == EventKind.SURFACE_CONTACT).count());
        assertEquals(failAt, delivered.get(delivered.size() - 1).instant(), "nothing after the end");
    }

    private static final class Ineligible extends Paths.Wrapped {
        private final long from;

        Ineligible(Trajectory inner, long from) {
            super(inner);
            this.from = from;
        }

        @Override
        public Segment segment(long t) {
            Segment s = inner.segment(t);
            boolean later = t >= from;
            return new Segment(later ? from : s.start(), later ? s.end() : from, s.body(), s.mu(), s.model(),
                !later, later ? Segment.Cause.MODEL_CHANGE : s.cause());
        }
    }

    @Test
    void predictableUntil() {
        World.Run run = new World.Run(NOW);
        Propulsion engine = new Propulsion(1000, 2000, 3000);
        FlightState anchor = new FlightState(0, K.elements(K.MU_EARTH, 8e6, 0.001, 0, 0.2, 0, 0), 100);
        KeplerCoast low = K.coast(K.EARTH, 0, K.elements(K.MU_EARTH, 7e6, 0.01, 1, 0.3, 0, 0));
        run.schedule.add(K.uuid(1), reg(low, 1));
        run.schedule.add(K.uuid(2), reg(new PoweredTrajectory(K.CATALOG, K.EARTH, engine, anchor, List.of(),
            false), 1));
        run.schedule.add(K.uuid(3), reg(new KeplerCoast(K.CATALOG,
            new spacemod.frames.AstroState(K.EARTH, NOW, K.elements(K.MU_EARTH, 9e6, 0.01, 1, 0.3, 0, 0)),
            true), 1));
        run.schedule.add(K.uuid(4), reg(K.coast(K.SUN, 0, K.sv(1.495e13, 0, 0, 30_000, 2000, 0)), 1));
        run.schedule.add(K.uuid(5), reg(new Ineligible(Paths.still(3e7, 0, 0), 500 * K.S + 1), 1));
        run.schedule.add(K.uuid(6), reg(new Ineligible(Paths.still(4e7, 0, 0), NOW - 1), 1));
        run.schedule.add(K.uuid(7), new EventSchedule.Registration(low, 1, 400 * K.S));
        assertEquals(Long.MAX_VALUE, run.schedule.predictableUntil(K.uuid(1)));
        assertEquals(NOW, run.schedule.predictableUntil(K.uuid(2)), "powered flight is not warp eligible");
        assertEquals(NOW, run.schedule.predictableUntil(K.uuid(3)), "accuracy already lost");
        assertEquals(Long.MAX_VALUE, run.schedule.predictableUntil(K.uuid(4)), "accuracy does not depend on time (CORE-14 R3)");
        assertEquals(500 * K.S + 1, run.schedule.predictableUntil(K.uuid(5)));
        assertEquals(NOW, run.schedule.predictableUntil(K.uuid(6)));
        assertEquals(400 * K.S, run.schedule.predictableUntil(K.uuid(7)));
    }

    // R10.4

    @Test
    void theHorizon() {
        assertEquals(K.DAY, EventSchedule.Settings.defaults().horizonMicros());
        assertEquals(EventSearch.Limits.defaults(), EventSchedule.Settings.defaults().limits());
        for (long horizon : new long[] {1, K.S, 7 * K.DAY}) {
            World.Run run = new World.Run(NOW, new EventSchedule.Settings(horizon, EventSearch.Limits.defaults()));
            run.schedule.add(K.uuid(1), reg(K.coast(K.EARTH, 0, ScheduleTest.low()), 1));
            run.checkHorizon();
            run.schedule.watch(new EventSchedule.Watch(K.MOON, 3.8e8));
            run.checkHorizon();
            for (int i = 0; i < 20; i++) {
                run.step(run.clock.micros() + 3000 * K.S);
                run.checkHorizon();
            }
            run.schedule.unwatch(new EventSchedule.Watch(K.MOON, 3.8e8));
            run.checkHorizon();
        }
    }

    @Test
    void theHorizonSaturates() {
        UniverseClock clock = UniverseClock.ofMicros(Long.MAX_VALUE - 1000);
        EventSchedule schedule = new EventSchedule(K.CATALOG, clock, EventSchedule.Settings.defaults());
        schedule.watch(new EventSchedule.Watch(null, 1));
        assertEquals(Long.MAX_VALUE, schedule.predictedThrough());
        UniverseClock early = UniverseClock.ofMicros(5);
        EventSchedule far = new EventSchedule(K.CATALOG, early,
            new EventSchedule.Settings(Long.MAX_VALUE, EventSearch.Limits.defaults()));
        far.watch(new EventSchedule.Watch(null, 1));
        assertEquals(Long.MAX_VALUE, far.predictedThrough());
    }

    @Test
    void anEmptyScheduleJustMovesTheClock() {
        World.Run run = new World.Run(NOW);
        assertEquals(List.of(), run.schedule.upcoming());
        EventSchedule.Delivery d = run.step(NOW + 365 * K.DAY);
        assertEquals(NOW + 365 * K.DAY, d.reached());
        assertEquals(List.of(), d.events());
        run.checkHorizon();
    }

    // R10.6: cost

    @Test
    void aRecordChangeRepeatsNoUnrelatedSearch() {
        // Y and Z cross a watched range slowly in the noise: an expensive pair. X is far from both.
        double range = 2000;
        double speed = 1e-3;
        Trajectory x = Paths.still(-3e7, 0, 0);
        Trajectory y = Paths.still(3e7, 0, 0);
        Trajectory z = new Paths.Noisy(0, new double[] {3e7 + range - speed * 300, 0, 0},
            new double[] {speed, 0, 0}, 1e-6);
        Paths.Counting cy = new Paths.Counting(y);
        Paths.Counting cz = new Paths.Counting(z);
        EventSchedule.Watch watch = new EventSchedule.Watch(null, range);

        long[] withOne = new long[2];
        for (int other = 0; other < 2; other++) {
            Paths.Counting c = other == 0 ? cy : cz;
            World.Run two = new World.Run(NOW);
            two.schedule.watch(watch);
            two.schedule.add(K.uuid(1), reg(x, 1));
            two.schedule.add(K.uuid(2 + other), reg(c, 1));
            c.reset();
            two.schedule.replace(K.uuid(1), reg(x, 1));
            withOne[other] = c.calls();
        }

        World.Run run = new World.Run(NOW);
        run.schedule.watch(watch);
        run.schedule.add(K.uuid(1), reg(x, 1));
        run.schedule.add(K.uuid(2), reg(cy, 1));
        cy.reset();
        run.schedule.add(K.uuid(3), reg(cz, 1));
        long expensive = cy.calls();
        long allowedY = 2 * withOne[0] + 64;
        long allowedZ = 2 * withOne[1] + 64;
        assertTrue(expensive > 4 * Math.max(allowedY, allowedZ),
            "suite setup: the pair is not expensive: " + expensive + " vs " + allowedY);

        cy.reset();
        cz.reset();
        run.schedule.replace(K.uuid(1), reg(x, 1));
        assertTrue(cy.calls() <= allowedY, "Y: " + cy.calls() + " calls, allowed " + allowedY);
        assertTrue(cz.calls() <= allowedZ, "Z: " + cz.calls() + " calls, allowed " + allowedZ);

        // Nor does adding or removing another object.
        cy.reset();
        cz.reset();
        run.schedule.add(K.uuid(4), reg(Paths.still(0, 3e7, 0), 1));
        run.schedule.remove(K.uuid(4));
        assertTrue(cy.calls() <= allowedY, "add, Y: " + cy.calls());
        assertTrue(cz.calls() <= allowedZ, "add, Z: " + cz.calls());
    }

    // R10.8

    @ParameterizedTest
    @ValueSource(longs = {1000, 6000})
    void aSearchLimitHoldsTheClock(long limit) {
        double range = 2000;
        for (boolean noisy : new boolean[] {false, true}) {
            World.Run run = new World.Run(NOW,
                new EventSchedule.Settings(K.DAY, new EventSearch.Limits(limit)));
            Trajectory a = Paths.still(3e7, 0, 0);
            Trajectory b = noisy
                ? new Paths.Noisy(0, new double[] {3e7 + range, 0, 0}, new double[] {0, 0, 0}, 1e-7)
                : Paths.still(3e7 + range, 0, 0);
            run.schedule.add(K.uuid(1), reg(a, 1));
            run.schedule.add(K.uuid(2), reg(b, 1));
            // Unrelated, with an event later than anything the limited pair reaches here.
            run.schedule.add(K.uuid(3), new EventSchedule.Registration(Paths.still(5e7, 0, 0), 1, NOW + 10 * K.S));
            run.schedule.watch(new EventSchedule.Watch(null, range));
            run.limited = true;
            LongToDoubleFunction d = Ref.d(K.object(1, a), K.object(2, b));

            List<Long> limits = new ArrayList<>();
            List<Long> changes = new ArrayList<>();
            int steps = 0;
            while (limits.size() < 4) {
                EventSchedule.Delivery delivery = run.step(NOW + K.DAY);
                assertTrue(++steps < 100_000, "no progress");
                assertTrue(delivery.reached() < NOW + 10 * K.S, "passed the incomplete pair");
                for (Event e : delivery.events()) {
                    assertEquals(List.of(id(1), id(2)), e.subjects(), e.toString());
                    assertEquals(range, e.parameter());
                    assertEquals(d.applyAsDouble(e.instant()), e.value());
                    if (e.kind() == EventKind.SEARCH_LIMIT) {
                        assertTrue(limits.isEmpty() || e.instant() > limits.get(limits.size() - 1),
                            "no progress past " + e.instant());
                        limits.add(e.instant());
                    } else if (!e.initial()) {
                        assertTrue(e.kind() == EventKind.RANGE_ENTRY || e.kind() == EventKind.RANGE_EXIT);
                        changes.add(e.instant());
                    }
                }
            }
            // Nothing was passed over: the clock is at the last limit.
            long reached = run.clock.micros();
            assertEquals(Ref.brute(d, range, NOW, reached), changes, "noisy " + noisy);
            run.assertNoEventTwice();
            run.schedule.remove(K.uuid(2));
            run.limited = false;
            run.checkHorizon();
            assertTrue(run.schedule.upcoming().stream().noneMatch(e -> e.subjects().contains(id(2))));
            assertEquals(NOW + 10 * K.S, run.step(NOW + K.DAY).reached());
        }
    }

    // The clock

    private static void everyCallThrows(EventSchedule s, UniverseClock clock, UUID id, Event event) {
        long at = clock.micros();
        EventSchedule.Registration r = reg(Paths.still(3e7, 0, 0), 1);
        EventSchedule.Watch w = new EventSchedule.Watch(null, 10);
        for (int i = 0; i < 2; i++) {
            assertThrows(IllegalStateException.class, s::now);
            assertThrows(IllegalStateException.class, s::upcoming);
            assertThrows(IllegalStateException.class, s::predictedThrough);
            assertThrows(IllegalStateException.class, () -> s.isCurrent(event));
            assertThrows(IllegalStateException.class, () -> s.trajectory(id));
            assertThrows(IllegalStateException.class, () -> s.revision(id));
            assertThrows(IllegalStateException.class, () -> s.predictableUntil(id));
            assertThrows(IllegalStateException.class, () -> s.add(K.uuid(99), r));
            assertThrows(IllegalStateException.class, () -> s.replace(id, r));
            assertThrows(IllegalStateException.class, () -> s.remove(id));
            assertThrows(IllegalStateException.class, () -> s.watch(w));
            assertThrows(IllegalStateException.class, () -> s.unwatch(w));
            assertThrows(IllegalStateException.class, () -> s.advance(at + K.S));
        }
        assertEquals(at, clock.micros());
    }

    @Test
    void aClockMovedBehindTheSchedulesBackIsRefused() {
        for (long moved : new long[] {1, 50_000, K.DAY * 40}) {
            World.Run run = new World.Run(NOW);
            run.schedule.add(K.uuid(1), reg(K.coast(K.EARTH, 0, ScheduleTest.low()), 1));
            run.step(NOW + K.DAY);
            Event event = run.delivered.get(0);
            run.clock.advance(moved);
            everyCallThrows(run.schedule, run.clock, K.uuid(1), event);
        }
    }

    @Test
    void aCallThatThrowsLeavesTheClock() {
        World.Run run = new World.Run(NOW,
            new EventSchedule.Settings(10 * K.S, EventSearch.Limits.defaults()));
        Paths.Exploding bomb = new Paths.Exploding(Paths.linear(0, 3e7, 0, 0, -100, 0, 0));
        run.schedule.add(K.uuid(1), reg(bomb, 1));
        run.schedule.watch(new EventSchedule.Watch(K.EARTH, 2e7));
        assertThrows(IllegalArgumentException.class, () -> run.schedule.advance(NOW - 1));
        assertEquals(NOW, run.clock.micros());
        bomb.armed = true;
        long target = NOW + 30 * K.DAY;
        Optional<RuntimeException> thrown = Optional.empty();
        try {
            assertNotNull(run.schedule.advance(target));
        } catch (RuntimeException e) {
            thrown = Optional.of(e);
        }
        if (thrown.isPresent()) {
            assertEquals(NOW, run.clock.micros(), "clock moved by a call that threw " + thrown.get());
        }
    }
}
