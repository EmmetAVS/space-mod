package core11;

import java.util.List;
import java.util.OptionalLong;
import java.util.Random;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;

/** R3, the {@code FlightPath.at} row. */
class SmoothFlightTest {
    /** One family for the burns, one for burns with a dry tank part-way, one for coasts. */
    private record Kinds(Smooth.Family burn, Smooth.Family dry, Smooth.Family coast) {}

    private static void sweep(String name, List<Flights.Flight> flights, boolean hasDry) {
        Kinds kinds = new Kinds(Smooth.family("flight-" + name + "-burn"),
            Smooth.family("flight-" + name + "-dry"), Smooth.family("flight-" + name + "-coast"));
        Random g = C.rng("flight-" + name);
        for (Flights.Flight flight : flights) {
            one(kinds, flight, g);
        }
        System.out.println(name + ": " + flights.size() + " paths");
        // The dry-tank paths need not have a burn interval that stays wet throughout.
        List<Smooth.Family> measured = new java.util.ArrayList<>(List.of(hasDry ? kinds.dry : kinds.burn,
            kinds.coast));
        // Every family reports its ratios before any of them fails the test.
        AssertionError first = null;
        for (Smooth.Family f : measured) {
            try {
                f.check(true);
            } catch (AssertionError e) {
                if (first == null) {
                    first = e;
                } else {
                    first.addSuppressed(e);
                }
            }
        }
        if (first != null) {
            throw first;
        }
    }

    private static void one(Kinds kinds, Flights.Flight flight, Random g) {
        FlightPath path = flight.path();
        Smooth.Path p = Flights.smooth(flight, path);
        double floor = flight.body().minDistance();
        List<Long> bounds = flight.boundaries();
        long t0 = flight.anchor().time();
        OptionalLong dry = path.propellantExhaustedAt();
        int used = 0;
        for (int i = 0; i + 1 < bounds.size(); i++) {
            long b = bounds.get(i);
            long e = bounds.get(i + 1);
            double[] atB = p.at(b);
            if (atB == null) {
                continue;
            }
            Burn burn = flight.burnAt(b);
            Smooth.Family f = burn == null || atB[6] == 0 ? kinds.coast
                : dry.isPresent() && dry.getAsLong() > b && dry.getAsLong() < e ? kinds.dry : kinds.burn;
            long usedBefore = f.s1Count;
            String what = "interval [" + b + ", " + e + "] of " + flight.describe();
            TreeSet<Long> centres = new TreeSet<>();
            centres.add(b);
            centres.add(e);
            if (dry.isPresent() && dry.getAsLong() > b && dry.getAsLong() < e) {
                centres.add(dry.getAsLong());
                for (long after : new long[] {C.S, 3600 * C.S, C.DAY, 29 * C.DAY}) {
                    centres.add(dry.getAsLong() + after);
                }
            }
            // Places where a stepping method or a double's spacing is likely to change.
            for (long step = C.S; step < e - b; step *= 4) {
                centres.add(b + step);
                centres.add(b + step / 1_000_000 * 1_048_576);
            }
            centres.add(b + (e - b) / 2);
            if (burn == null || atB[6] == 0) {
                var coast = new Coasts.Coast(flight.id(), flight.body(),
                    java.util.Arrays.copyOf(atB, 6), Math.min(C.HOP, e - b));
                for (long offset : Coasts.interesting(coast)) {
                    centres.add(b + offset);
                }
            }
            for (long centre : centres) {
                if (centre < b || centre > e) {
                    continue;
                }
                // Inside the interval, so that a violation is counted against the right family.
                long from = Math.max(Math.max(t0 + 1, b), centre - 150);
                long to = Math.min(Math.min(flight.end() - 1, e), centre + 150);
                Smooth.scan(f, p, from, to, floor, what);
                for (long reach : new long[] {1, 10, 300, 20_000, C.S, 60 * C.S}) {
                    pair(f, p, flight, b, e, burn, centre, centre + reach);
                    pair(f, p, flight, b, e, burn, centre + reach, centre);
                    pair(f, p, flight, b, e, burn, centre, centre - reach);
                    pair(f, p, flight, b, e, burn, centre - reach, centre);
                }
            }
            for (int k = 0; k < 500; k++) {
                long t = k % 3 == 0 ? b + C.logMicros(g, 1, e - b) : b + (long) (g.nextDouble() * (e - b));
                t = Math.max(t0 + 1, Math.min(flight.end() - 1, t));
                Smooth.s1(f, p, t, floor, what);
                long reach = C.logMicros(g, 1, k % 8 == 0 ? e - b : Math.min(e - b, 100 * C.S));
                pair(f, p, flight, b, e, burn, g.nextBoolean() ? t + reach : t - reach, t);
            }
            used += (int) (f.s1Count - usedBefore);
        }
        if (used < 100) {
            throw new AssertionError("suite or candidate defect: " + flight.id() + " gave only " + used
                + " usable samples: " + path.at(flight.end()));
        }
    }

    private static void pair(Smooth.Family f, Smooth.Path p, Flights.Flight flight, long b, long e, Burn burn,
            long s, long t) {
        if (s == t || s < b || s > e || t < b || t > e) {
            return;
        }
        double[] ps = p.at(s);
        double[] pt = p.at(t);
        if (ps == null || pt == null) {
            f.skipped++;
            return;
        }
        double[] early = s < t ? ps : pt;
        double[] late = s < t ? pt : ps;
        double thrust = 0;
        if (burn != null && early[6] > 0) {
            thrust = burn.throttle() * flight.propulsion().maxThrust()
                / (flight.propulsion().dryMass() + late[6]);
        }
        double m;
        long span = Math.abs(t - s);
        if (span <= C.S) {
            m = Smooth.shortDistance(ps, pt, s, t);
        } else {
            m = Math.min(C.radius(ps), C.radius(pt));
            for (int i = 1; i < 64; i++) {
                double[] mid = p.at(Math.min(s, t) + span / 64 * i);
                if (mid == null) {
                    f.skipped++;
                    return;
                }
                m = Math.min(m, C.radius(mid));
            }
        }
        Smooth.s2(f, ps, pt, s, t, m, flight.body().mu(), thrust, flight.body().minDistance(),
            () -> "interval [" + b + ", " + e + "] of " + flight.describe());
    }

    @Test
    void fixedThrust() {
        sweep("fixed", Flights.fixed(), false);
    }

    @Test
    void turningThrust() {
        sweep("turning", Flights.turning(), false);
    }

    @Test
    void tankRunsDry() {
        sweep("dry", Flights.dry(), true);
    }

    @Test
    void randomPaths() {
        sweep("random", Flights.random(), false);
    }
}
