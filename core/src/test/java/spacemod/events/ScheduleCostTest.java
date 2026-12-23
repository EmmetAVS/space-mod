package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.events.EventSchedule.Registration;
import spacemod.events.EventSchedule.Watch;
import spacemod.events.Synthetic.Counting;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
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

    /** S1 to S3 as {@code prototypes/CORE-04/EventSearchSpike} builds them. */
    @Test
    void referenceCasesOfCoreFour() {
        EventSearch search = new EventSearch(Orbits.CATALOG);
        Subject a = Subject.object(Orbits.id(1), Orbits.s1First());
        Subject b = Subject.object(Orbits.id(2), Orbits.s1Second());
        crossings("S1 crossing orbits, 2 km range, a day", search, a, b, 2000, 6);
        closest("S1 closest approach, 20 s window", search, a, b, 29_990 * S, 30_010 * S);

        // S2: flying together, 2.05 km apart along the track, 0.3 m/s apart radially.
        StateVector lead = Orbits.circular(400e3, 30, 2050 / (Orbits.R_EARTH + 400e3));
        Vector3 up = lead.position().scale(1 / lead.position().norm());
        Subject c = Subject.object(Orbits.id(3),
                Orbits.coast(Orbits.circular(400e3, 30, 0), 0));
        Subject d = Subject.object(Orbits.id(4), Orbits.coast(
                new StateVector(lead.position(), lead.velocity().plus(up.scale(0.3))), 0));
        crossings("S2 co-orbiting, 2 km range, a day", search, c, d, 2000, 31);
        closest("S2 closest approach, 6000 s window", search, c, d, 0, 6000 * S);

        Subject craft = Subject.object(Orbits.id(5), Orbits.s3());
        Subject earth = Subject.body(Orbits.CATALOG, BodyCatalog.EARTH);
        crossings("S3 atmosphere top (100 km), a day", search, craft, earth,
                Orbits.R_EARTH + 100e3, 31);
        crossings("S3 surface (not reached), a day", search, craft, earth, Orbits.R_EARTH, 0);
        long t = System.nanoTime();
        int apsides = search.apsides(craft, 0, Orbits.DAY).size();
        System.out.printf("COST S3 apsides, a day: %d events, %.1f ms%n", apsides,
                (System.nanoTime() - t) / 1e6);
    }

    /** S10: fifty craft between 300 and 2,000 km, every pair, 2 km range, one day. */
    @Test
    void fiftyCraftOfCoreFourSearchedPairByPair() {
        Random random = new Random(3);
        List<Subject> craft = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            double p = Orbits.R_EARTH + 300e3 + random.nextDouble() * 1_700e3;
            double q = i % 2 == 0 ? p : Orbits.R_EARTH + 300e3 + random.nextDouble() * 1_700e3;
            double rp = Math.min(p, q);
            double ra = Math.max(p, q);
            StateVector periapsis = new StateVector(new Vector3(rp, 0, 0),
                    new Vector3(0, Math.sqrt(Orbits.MU * (2 / rp - 2 / (rp + ra))), 0));
            StateVector turned = rotate(periapsis, 2 * Math.PI * random.nextDouble(),
                    Math.acos(1 - 2 * random.nextDouble()), 2 * Math.PI * random.nextDouble());
            craft.add(Subject.object(Orbits.id(100 + i), Orbits.coast(
                    Orbits.propagate(turned, Orbits.MU, -6_000 * random.nextDouble()), 0)));
        }
        EventSearch search = new EventSearch(Orbits.CATALOG);
        long t = System.nanoTime();
        long evaluations = 0;
        int instants = 0;
        for (int i = 0; i < craft.size(); i++) {
            for (int j = i + 1; j < craft.size(); j++) {
                EventSearch.Crossings r = search.crossings(craft.get(i), craft.get(j), 2000, 0,
                        Orbits.DAY);
                assertEquals(EventSearch.End.COMPLETE, r.end());
                evaluations += r.evaluations();
                instants += r.instants().size();
            }
        }
        System.out.printf("COST S10 50 craft, 1225 pairs, 2 km range, a day: %d instants,"
                + " %,d evaluations, %.1f ms%n", instants, evaluations,
                (System.nanoTime() - t) / 1e6);
        assertEquals(0, instants);
    }

    private static void crossings(String name, EventSearch search, Subject a, Subject b,
            double range, int expected) {
        long t = System.nanoTime();
        EventSearch.Crossings r = search.crossings(a, b, range, 0, Orbits.DAY);
        System.out.printf("COST %s: %d instants, %,d evaluations, %.1f ms%n", name,
                r.instants().size(), r.evaluations(), (System.nanoTime() - t) / 1e6);
        assertEquals(EventSearch.End.COMPLETE, r.end());
        assertEquals(expected, r.instants().size(), name);
    }

    private static void closest(String name, EventSearch search, Subject a, Subject b, long from,
            long to) {
        long t = System.nanoTime();
        EventSearch.Extremum r = search.extremum(a, b, true, from, to, 0.001);
        double ms = (System.nanoTime() - t) / 1e6;
        Event event = r.event().orElseThrow();
        System.out.printf("COST %s (tolerance 1 mm): %.3f m at %.6f s, %,d evaluations, %.1f ms%n",
                name, event.value(), event.instant() / 1e6, r.evaluations(), ms);
        assertEquals(EventSearch.End.COMPLETE, r.end());
        // Sampled every 10 ms, by evaluation alone.
        double least = Double.POSITIVE_INFINITY;
        for (long s = from; s <= to; s += 10_000) {
            least = Math.min(least,
                    Reference.distance(Orbits.CATALOG, a.trajectory(), b.trajectory(), s));
        }
        System.out.printf("COST %s: least of samples every 10 ms %.4f m, found %.4f m%n", name,
                least, event.value());
        assertTrue(event.value() <= least + r.effectiveTolerance(), name);
    }

    private static StateVector rotate(StateVector s, double node, double inclination,
            double argument) {
        UnaryOperator<Vector3> turn = p -> {
            double x = p.x() * Math.cos(argument) - p.y() * Math.sin(argument);
            double y = p.x() * Math.sin(argument) + p.y() * Math.cos(argument);
            double y2 = y * Math.cos(inclination);
            double z = y * Math.sin(inclination);
            return new Vector3(x * Math.cos(node) - y2 * Math.sin(node),
                    x * Math.sin(node) + y2 * Math.cos(node), z);
        };
        return new StateVector(turn.apply(s.position()), turn.apply(s.velocity()));
    }
}
