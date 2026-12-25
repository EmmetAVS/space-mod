package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import core07.World.Obj;
import core07.World.Structural;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;

/** Acceptance item 10 and R8 to R10: many objects, many kinds, order, stepping and record changes. */
@Timeout(1200)
final class ScheduleTest {
    static final long NOW = 1000 * K.S;
    static final long END = NOW + K.DAY;

    static StateVector low() {
        double e = 0.038;
        return K.elements(K.MU_EARTH, (K.R_EARTH + 90_000) / (1 - e), e, 0, 0.5, 0.3, 0.2);
    }

    /** Two objects 5 m apart at t = 30000 s, moving in opposite directions. */
    private static StateVector[] headOn() {
        long when = 30_000 * K.S;
        StateVector c = K.elements(K.MU_EARTH, 7.6e6, 0.01, 1.0, 0.8, 1.2, 0.4);
        StateVector at = K.state(K.coast(K.EARTH, 0, c), when);
        Vector3 up = at.position().scale(1 / at.position().norm());
        StateVector d = K.propagate(new StateVector(at.position().plus(up.scale(5)),
            at.velocity().scale(-1)), K.MU_EARTH, -30_000);
        return new StateVector[] {c, d};
    }

    private static Obj powered() {
        Propulsion engine = new Propulsion(1000, 5000, 3000);
        FlightState anchor = new FlightState(0, K.elements(K.MU_EARTH, 8e6, 0.001, 2, 0.2, 0, 0), 400);
        Vector3 none = K.v(0, 0, 0);
        List<Burn> burns = List.of(new Burn(1500 * K.S, 1600 * K.S + 1, 1, K.v(0, 1, 0), none),
            new Burn(1600 * K.S + 1, 1650 * K.S + 1, 1, K.v(0, 0, 1), none),
            new Burn(3000 * K.S + 7, 3600 * K.S, 1, K.v(1, 0, 0), none));
        long out = new FlightPath(K.MU_EARTH, engine, anchor, burns).propellantExhaustedAt().orElseThrow();
        return Obj.plain(6, new PoweredTrajectory(K.CATALOG, K.EARTH, engine, anchor, burns, false), 4,
            List.of(new Structural(EventKind.BURN_START, 1500 * K.S),
                new Structural(EventKind.BURN_END, 1650 * K.S + 1),
                new Structural(EventKind.BURN_START, 3000 * K.S + 7),
                new Structural(EventKind.PROPELLANT_EXHAUSTED, out)));
    }

    @SuppressWarnings("deprecation")     // REANCHOR, which no core trajectory reports any more
    private static Obj segmented() {
        long[] cuts = {2000 * K.S + 1, 2500 * K.S, 4000 * K.S, 4100 * K.S, 4200 * K.S};
        return Obj.plain(7, new Paths.Segmented(Paths.still(3e7, 1e6, 0), cuts,
                List.of(Segment.Cause.MODEL_CHANGE, Segment.Cause.REANCHOR, Segment.Cause.BURN_START,
                    Segment.Cause.BURN_END, Segment.Cause.PROPELLANT_EXHAUSTED)), 4,
            List.of(new Structural(EventKind.SEGMENT_CHANGE, cuts[0]),
                new Structural(EventKind.BURN_START, cuts[2]),
                new Structural(EventKind.BURN_END, cuts[3]),
                new Structural(EventKind.PROPELLANT_EXHAUSTED, cuts[4])));
    }

    static World world() {
        World w = new World();
        w.put(Obj.coast(1, K.EARTH, 0, low(), 5));
        w.put(Obj.coast(2, K.EARTH, 0, low(), 5));
        w.put(Obj.coast(3, K.EARTH, 0, K.elements(K.MU_EARTH, 6.6e6, 0.1, 2.0, 1.1, 0, 0), 3));
        StateVector[] pair = headOn();
        w.put(Obj.coast(4, K.EARTH, 0, pair[0], 10));
        w.put(Obj.coast(5, K.EARTH, 0, pair[1], 10));
        w.put(powered());
        w.put(segmented());
        w.put(Obj.coast(8, K.EARTH, 0, K.elements(K.MU_EARTH, 7.4e6, 0.02, 3.0, 0.3, 2.0, 1.0), 5)
            .committed(20_000 * K.S + 3));
        w.watches.add(new EventSchedule.Watch(null, 2e6));
        w.watches.add(new EventSchedule.Watch(K.EARTH, 7e6));
        w.watches.add(new EventSchedule.Watch(K.MOON,
            K.state(K.coast(K.EARTH, 0, low()), 40_000 * K.S).position()
                .minus(K.CATALOG.state(K.MOON, 40_000 * K.S).position()).norm()));
        return w;
    }

    private static List<Event> upTo(List<Event> events, long instant) {
        return events.stream().filter(e -> e.instant() <= instant).toList();
    }

    private static boolean involves(Event e, Obj o) {
        return e.subjects().contains(o.name());
    }

    private static Map<World.Key, List<Long>> withInitial(World w, long now, long to) {
        Map<World.Key, List<Long>> out = w.expected(now, to);
        out.putAll(w.initial(now));
        return out;
    }

    @Test
    void predictionsAndDeliveriesMatchTheReference() {
        World w = world();
        World.Run run = new World.Run(NOW);
        w.watches.forEach(run.schedule::watch);
        run.checkHorizon();
        for (Obj o : w.objects.values()) {
            run.schedule.add(o.id(), o.registration());
            run.checkHorizon();
        }
        Map<World.Key, List<Long>> expected = withInitial(w, NOW, END);
        World.assertMatches(expected, upTo(run.schedule.upcoming(), END));
        for (Event e : upTo(run.schedule.upcoming(), END)) {
            w.assertFields(e, Map.of());
            assertTrue(run.schedule.isCurrent(e));
        }

        List<Event> delivered = run.to(END);
        World.assertMatches(expected, delivered);
        run.assertNoEventTwice();
        run.checkHorizon();
        delivered.forEach(e -> w.assertFields(e, Map.of()));

        EnumSet<EventKind> missing = EnumSet.range(EventKind.SEGMENT_CHANGE, EventKind.IMPACT_CANDIDATE);
        delivered.forEach(e -> missing.remove(e.kind()));
        missing.remove(EventKind.PREDICTION_END);
        assertEquals(EnumSet.noneOf(EventKind.class), missing, "suite setup: kinds not exercised");
        assertTrue(delivered.stream().anyMatch(e -> e.kind() == EventKind.PREDICTION_END));
        assertTrue(delivered.stream().anyMatch(e -> e.kind() == EventKind.IMPACT_CANDIDATE && !e.initial()),
            "suite setup: no swept impact");
    }

    @Test
    void deliveryDoesNotDependOnTheSteps() {
        World w = world();
        World.Run one = new World.Run(NOW);
        w.addAll(one.schedule);
        one.to(END);

        World.Run many = new World.Run(NOW);
        w.addAll(many.schedule);
        Random random = new Random(23);
        List<Long> targets = new ArrayList<>(random.longs(999, NOW + 1, END).sorted().boxed().toList());
        targets.add(END);
        for (long target : targets) {
            many.to(target);
        }
        assertEquals(one.delivered, many.delivered);

        World.Run shortSighted = new World.Run(NOW,
            new EventSchedule.Settings(600 * K.S, EventSchedule.Settings.defaults().limits()));
        w.addAll(shortSighted.schedule);
        shortSighted.checkHorizon();
        shortSighted.to(END);
        assertEquals(one.delivered, shortSighted.delivered);

        // Steps that end exactly on, just before and just after event instants.
        World.Run edges = new World.Run(NOW);
        w.addAll(edges.schedule);
        int i = 0;
        for (Event e : one.delivered) {
            long target = e.instant() + (i++ % 3) - 1;
            if (target > edges.clock.micros()) {
                edges.to(target);
            }
        }
        edges.to(END);
        assertEquals(one.delivered, edges.delivered);
    }

    @Test
    void aStepOfAYearStopsAtEveryEvent() {
        World w = world();
        World.Run day = new World.Run(NOW);
        w.addAll(day.schedule);
        day.to(END);
        World.Run year = new World.Run(NOW);
        w.addAll(year.schedule);
        List<Event> got = new ArrayList<>();
        for (int i = 0; i < 80; i++) {
            got.addAll(year.step(NOW + 365 * K.DAY).events());
            year.checkHorizon();
        }
        assertTrue(got.size() >= 80);
        assertEquals(day.delivered.subList(0, got.size()), got);
    }

    @Test
    void removeAndReplaceDiscardExactlyTheirOwnEvents() {
        World w = world();
        World.Run run = new World.Run(NOW);
        w.addAll(run.schedule);
        List<Event> before = upTo(run.schedule.upcoming(), END);

        Obj removed = w.objects.get(K.uuid(3));
        run.schedule.remove(removed.id());
        run.checkHorizon();
        assertEquals(before.stream().filter(e -> !involves(e, removed)).toList(),
            upTo(run.schedule.upcoming(), END));
        for (Event e : before) {
            assertEquals(!involves(e, removed), run.schedule.isCurrent(e), "isCurrent " + e);
        }
        w.objects.remove(removed.id());

        // Replace object 4 by a different orbit; its events come from the new record, from now on.
        Obj old = w.objects.get(K.uuid(4));
        before = upTo(run.schedule.upcoming(), END);
        StateVector now4 = K.state(old.t(), NOW);
        Obj changed = Obj.coast(4, K.EARTH, NOW,
            new StateVector(now4.position(), now4.velocity().scale(1.01)), 10);
        run.schedule.replace(changed.id(), changed.registration());
        w.put(changed);
        run.checkHorizon();
        assertEquals(1, run.schedule.revision(changed.id()));
        assertTrue(run.schedule.trajectory(changed.id()) == changed.t());
        List<Event> after = upTo(run.schedule.upcoming(), END);
        assertEquals(before.stream().filter(e -> !involves(e, old)).toList(),
            after.stream().filter(e -> !involves(e, changed)).toList(), "unrelated events changed");
        for (Event e : before) {
            assertEquals(!involves(e, old), run.schedule.isCurrent(e), "isCurrent " + e);
        }
        Map<World.Key, List<Long>> expected = w.expected(NOW, END);
        // Initial notices of the other objects are still pending; object 4's are not made again.
        Map<World.Key, List<Long>> notices = w.initial(NOW);
        notices.keySet().removeIf(k -> k.subjects().contains(changed.name())
            && after.stream().noneMatch(e -> e.initial() && e.kind() == k.kind()
                && e.subjects().equals(k.subjects()) && e.parameter() == k.parameter()));
        expected.putAll(notices);
        World.assertMatches(expected, after);
        Map<String, Long> revisions = Map.of(changed.name(), 1L);
        after.forEach(e -> w.assertFields(e, revisions));
        after.forEach(e -> assertTrue(run.schedule.isCurrent(e)));

        List<Event> delivered = run.to(END);
        assertEquals(after, delivered);
        run.assertNoEventTwice();
    }

    @Test
    void aReanchoredRecordRepeatsNothing() {
        World w = world();
        World.Run run = new World.Run(NOW);
        w.addAll(run.schedule);
        Obj target = w.objects.get(K.uuid(1));
        long at = NOW;
        Map<String, Long> revisions = new java.util.HashMap<>();
        // Replace the object's record at the instant of one of its own events, several times.
        for (int i = 0; i < 4; i++) {
            Event next = run.schedule.upcoming().stream()
                .filter(e -> e.instant() > run.clock.micros() + 500 * K.S && involves(e, target))
                .findFirst().orElseThrow();
            at = next.instant();
            assertTrue(run.to(at).contains(next));
            KeplerCoast coast = new KeplerCoast(K.CATALOG, K.ok(run.schedule.trajectory(target.id()), at).state(),
                false);
            run.schedule.replace(target.id(), new EventSchedule.Registration(coast, target.radius()));
            run.checkHorizon();
            revisions.put(target.name(), i + 1L);
            assertEquals(i + 1L, run.schedule.revision(target.id()));
            assertFalse(run.schedule.isCurrent(next));
            long instant = at;
            assertTrue(run.schedule.upcoming().stream().noneMatch(e -> e.instant() == instant
                && involves(e, target)), "an event at the instant of the change");
        }
        run.to(END);
        run.assertNoEventTwice();
        // Everything that does not involve the object is as in a run without changes.
        World.Run plain = new World.Run(NOW);
        w.addAll(plain.schedule);
        plain.to(END);
        assertEquals(plain.delivered.stream().filter(e -> !involves(e, target)).toList(),
            run.delivered.stream().filter(e -> !involves(e, target)).toList());
        // And the object's own events are those of the same motion.
        List<Event> mine = plain.delivered.stream().filter(e -> involves(e, target)).toList();
        List<Event> changed = run.delivered.stream().filter(e -> involves(e, target)).toList();
        assertEquals(mine.size(), changed.size(), "same motion, same events");
        for (int i = 0; i < mine.size(); i++) {
            assertEquals(mine.get(i).kind(), changed.get(i).kind());
            assertEquals(mine.get(i).subjects(), changed.get(i).subjects());
            assertTrue(Math.abs(mine.get(i).instant() - changed.get(i).instant()) <= 20,
                mine.get(i).instant() + " vs " + changed.get(i).instant());
        }
    }

    @Test
    void changesMadeWhileHandlingADeliveryTakeEffectThen() {
        World.Run run = new World.Run(NOW);
        UUID craft = K.uuid(1);
        UUID other = K.uuid(2);
        StateVector start = K.elements(K.MU_EARTH, 8e6, 0.01, 0, 0.2, 0, 0);
        run.schedule.add(craft, new EventSchedule.Registration(K.coast(K.EARTH, 0, start), 5));
        run.schedule.add(other, new EventSchedule.Registration(Paths.still(3e7, 0, 0), 5));
        Event first = run.schedule.upcoming().get(0);
        long at = first.instant();
        run.to(at);
        assertTrue(run.schedule.isCurrent(first));
        StateVector before = K.state(run.schedule.trajectory(craft), at - 1);
        PoweredTrajectory burn = new PoweredTrajectory(K.CATALOG, K.EARTH, new Propulsion(1000, 2000, 3000),
            new FlightState(at - 1, before, 100),
            List.of(new Burn(at, at + 10 * K.S, 1, K.v(0, 1, 0), K.v(0, 0, 0))), false);
        run.schedule.replace(craft, new EventSchedule.Registration(burn, 5));
        assertFalse(run.schedule.isCurrent(first));
        assertEquals(1, run.schedule.revision(craft));
        assertEquals(0, run.schedule.revision(other));
        // A second change at the same instant, of a suite trajectory whose segment begins now.
        run.schedule.replace(other, new EventSchedule.Registration(new Paths.Segmented(Paths.still(3e7, 0, 0),
            new long[] {at}, List.of(Segment.Cause.MODEL_CHANGE)), 5));
        EventSchedule.Delivery d = run.step(at + K.DAY);
        assertEquals(at, d.reached(), "delivered before the clock moves");
        assertEquals(List.of(EventKind.SEGMENT_CHANGE, EventKind.BURN_START),
            d.events().stream().map(Event::kind).toList());
        d.events().forEach(e -> assertTrue(run.schedule.isCurrent(e)));
        EventSchedule.Delivery next = run.step(at + K.DAY);
        assertEquals(at + 10 * K.S, next.reached());
        assertEquals(List.of(EventKind.BURN_END), next.events().stream().map(Event::kind).toList());
        run.schedule.remove(craft);
        assertFalse(run.schedule.isCurrent(next.events().get(0)));
        run.assertNoEventTwice();
    }

    @Test
    void restartPredictsTheSameLaterEvents() {
        World w = world();
        World.Run run = new World.Run(NOW);
        w.addAll(run.schedule);
        run.to(END);
        for (long restart : new long[] {NOW + 1, 5000 * K.S + 13,
            run.delivered.get(run.delivered.size() / 2).instant(), 30_000 * K.S - 700}) {
            World.Run again = new World.Run(restart);
            for (Obj o : w.objects.values()) {
                Obj kept = o.committed() < restart ? null : o;
                if (kept != null) {
                    again.schedule.add(kept.id(), kept.registration());
                }
            }
            w.watches.forEach(again.schedule::watch);
            again.checkHorizon();
            again.to(END);
            List<String> expected = run.delivered.stream()
                .filter(e -> e.instant() > restart)
                .filter(e -> restart <= 20_000 * K.S || !e.subjects().contains(K.uuid(8).toString()))
                .map(e -> e.kind() + " " + e.instant() + " " + e.subjects() + " " + e.parameter()).toList();
            List<String> got = again.delivered.stream()
                .filter(e -> e.instant() > restart)
                .map(e -> e.kind() + " " + e.instant() + " " + e.subjects() + " " + e.parameter()).toList();
            assertEquals(expected, got, "restart at " + restart);
        }
    }

    @Test
    void aCraftThatReachesTheMoon() {
        var moonBound = AcrossBodiesTest.moonBound();
        long now = moonBound.trajectory().start();
        World.Run run = new World.Run(now,
            new EventSchedule.Settings(2 * K.DAY, EventSchedule.Settings.defaults().limits()));
        run.schedule.add(K.uuid(1), new EventSchedule.Registration(moonBound.trajectory(), 3));
        List<Event> contacts = run.to(now + 2 * K.DAY).stream()
            .filter(e -> e.kind() == EventKind.SURFACE_CONTACT).toList();
        List<Long> expected = Ref.pieces(Ref.d(moonBound, K.centre(K.MOON)), K.R_MOON + 3, now, now + 2 * K.DAY,
            30 * K.S);
        assertEquals(1, contacts.size());
        assertEquals(expected.get(0), contacts.get(0).instant());
        assertEquals(List.of(K.uuid(1).toString(), K.MOON), contacts.get(0).subjects());
        assertEquals(K.R_MOON + 3, contacts.get(0).parameter());
        assertEquals(Ref.distance(moonBound, K.centre(K.MOON), expected.get(0)), contacts.get(0).value());
        assertEquals(ApsidesTest.bodyState(K.MOON, expected.get(0)), contacts.get(0).states().get(1).state());
    }
}
