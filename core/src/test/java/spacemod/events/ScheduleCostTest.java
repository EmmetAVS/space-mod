package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.events.EventSchedule.Registration;
import spacemod.events.EventSchedule.Watch;
import spacemod.events.Synthetic.Counting;
import spacemod.time.UniverseClock;

/**
 * R12: the cost of the reference cases and of a schedule of 50 craft with every pair watched. It
 * prints its figures; the assertions only keep it honest (the horizon holds, the clock is exact).
 */
@Tag("slow")
class ScheduleCostTest {
    private static final long S = Orbits.S;

    @Test
    void fiftyCraftAllPairsWatchedOverADay() {
        Random random = new Random(2026);
        UniverseClock clock = new UniverseClock();
        EventSchedule schedule = new EventSchedule(Orbits.CATALOG, clock,
                EventSchedule.Settings.defaults());
        List<Counting> craft = new ArrayList<>();
        long t0 = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            double altitude = 300e3 + random.nextDouble() * 1700e3;
            Counting c = new Counting(Orbits.coast(Orbits.circular(altitude,
                    random.nextDouble() * 98, random.nextDouble() * 2 * Math.PI), 0));
            craft.add(c);
            schedule.add(Orbits.id(100 + i), new Registration(c, 20));
        }
        schedule.watch(new Watch(null, 100e3));
        long setup = System.nanoTime() - t0;
        long calls = craft.stream().mapToLong(c -> c.calls.get()).sum();
        System.out.printf("COST setup: %d craft, %,d trajectory calls (both counted per craft),"
                + " %.2f s, %,d known events%n", craft.size(), calls, setup / 1e9,
                schedule.upcoming().size());
        assertTrue(schedule.predictedThrough() >= clock.micros() + Orbits.DAY);

        // The world runs at 50 ms a tick for a day: amortised cost per tick, extensions included.
        long ticks = Orbits.DAY / 50_000;
        long callsBefore = craft.stream().mapToLong(c -> c.calls.get()).sum();
        long start = System.nanoTime();
        int delivered = 0;
        long maxTick = 0;
        while (clock.micros() < Orbits.DAY) {
            long tick = System.nanoTime();
            long target = (clock.micros() / 50_000 + 1) * 50_000;
            EventSchedule.Delivery d = schedule.advance(target);
            delivered += d.events().size();
            maxTick = Math.max(maxTick, System.nanoTime() - tick);
        }
        long elapsed = System.nanoTime() - start;
        long callsAfter = craft.stream().mapToLong(c -> c.calls.get()).sum();
        System.out.printf("COST ticks: a day of %,d ticks of 50 ms, %,d events delivered, %.3f ms per tick"
                + " amortised, worst tick %.1f ms, %.1f trajectory calls per tick%n", ticks,
                delivered, elapsed / 1e6 / ticks, maxTick / 1e6,
                (callsAfter - callsBefore) / (double) ticks);
        assertTrue(schedule.predictedThrough() >= clock.micros() + Orbits.DAY);
        assertEquals(Orbits.DAY, clock.micros());
    }

    @Test
    void referenceCasesOfCoreFour() {
        EventSearch search = new EventSearch(Orbits.CATALOG);
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        long t = System.nanoTime();
        EventSearch.Crossings s1 = search.crossings(a, b, 2000, 0, Orbits.DAY);
        double s1ms = (System.nanoTime() - t) / 1e6;
        t = System.nanoTime();
        EventSearch.Extremum s2 = search.extremum(a, b, true, 29_990 * S, 30_010 * S, 0.001);
        double s2ms = (System.nanoTime() - t) / 1e6;
        Subject craft = Subject.object(Orbits.id(5), Orbits.s3());
        Subject earth = Subject.body(Orbits.CATALOG, spacemod.bodies.BodyCatalog.EARTH);
        t = System.nanoTime();
        EventSearch.Crossings s3 = search.crossings(craft, earth, Orbits.R_EARTH + 100e3, 0,
                Orbits.DAY);
        double s3ms = (System.nanoTime() - t) / 1e6;
        System.out.printf("COST S1 crossings of 2 km over a day: %d instants, %,d evaluations, %.1f ms%n",
                s1.instants().size(), s1.evaluations(), s1ms);
        System.out.printf("COST S2 closest approach in a 20 s window (tolerance 1 mm): %,d evaluations, %.1f ms%n",
                s2.evaluations(), s2ms);
        System.out.printf("COST S3 atmosphere top over a day: %d instants, %,d evaluations, %.1f ms%n",
                s3.instants().size(), s3.evaluations(), s3ms);
        assertEquals(6, s1.instants().size());
        assertEquals(31, s3.instants().size());
    }
}
