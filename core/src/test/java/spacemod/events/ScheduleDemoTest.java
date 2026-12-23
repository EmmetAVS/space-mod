package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import spacemod.time.UniverseClock;

/** The demonstration of the ExecPlan: two crossing orbits, a 2 km watch, a day. */
class ScheduleDemoTest {
    private static final UUID FIRST = Orbits.id(1);
    private static final UUID SECOND = Orbits.id(2);

    private static EventSchedule schedule(UniverseClock clock) {
        EventSchedule schedule =
                new EventSchedule(Orbits.CATALOG, clock, EventSchedule.Settings.defaults());
        schedule.add(FIRST, new EventSchedule.Registration(Orbits.s1First(), 5));
        schedule.add(SECOND, new EventSchedule.Registration(Orbits.s1Second(), 5));
        schedule.watch(new EventSchedule.Watch(null, 2000));
        return schedule;
    }

    private static List<Event> run(EventSchedule schedule, UniverseClock clock, long end,
            Random random) {
        List<Event> all = new ArrayList<>();
        while (clock.micros() < end) {
            long step = random == null ? end - clock.micros()
                    : 1 + random.nextLong(Math.min(end - clock.micros(), 200 * Orbits.S));
            EventSchedule.Delivery delivery = schedule.advance(clock.micros() + step);
            // The clock never stands ahead of an event the schedule still holds.
            for (Event event : schedule.upcoming()) {
                assertTrue(event.instant() >= clock.micros());
            }
            for (Event event : delivery.events()) {
                assertEquals(delivery.reached(), event.instant());
                all.add(event);
            }
        }
        return all;
    }

    @Test
    void rangeEventsOfTheCrossingOrbitsOfOneDay() {
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = schedule(clock);
        List<Event> events = run(schedule, clock, Orbits.DAY, null);
        List<Event> range = events.stream().filter(e -> e.kind() == EventKind.RANGE_ENTRY
                || e.kind() == EventKind.RANGE_EXIT).toList();
        for (Event e : events) {
            System.out.printf("t=%d  %s  %s  parameter=%s%n", e.instant(), e.kind(), e.subjects(),
                    e.parameter());
        }
        assertEquals(6, range.size());
    }

    @Test
    void oneAdvanceAndManyDeliverTheSameEvents() {
        UniverseClock one = new UniverseClock();
        List<Event> whole = run(schedule(one), one, Orbits.DAY, null);
        UniverseClock many = new UniverseClock();
        List<Event> parts = run(schedule(many), many, Orbits.DAY, new Random(1));
        assertEquals(whole, parts);
    }
}
