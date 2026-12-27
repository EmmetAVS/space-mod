package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.DepartureWindows;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Trajectory;

/** Acceptance criterion 6: R8. */
class RendezvousTest {
    @Test
    void windows() {
        T.Failures bad = new T.Failures();
        T.Worst arrival = new T.Worst("arrival / limit");
        Meet.Excess excess = new Meet.Excess();
        List<DepartureWindows> all = new ArrayList<>();
        for (Meet.Request r : Meet.windows()) {
            assertEquals(null, Meet.outside(r), "suite defect");
            DepartureWindows w = Meet.PLANNER.rendezvous(r.craft(), r.target(), r.q());
            all.add(w);
            Meet.check(r, w, bad, arrival);
            Meet.cheap(r, w, Meet.reference(r, w, Meet.FINENESS), bad, excess);
            assertTrue(w.best().isPresent(), r.name());
        }
        T.report("windows.txt", arrival + "\n" + excess.part() + "\n" + excess.best() + "\n" + all);
        bad.check("W1 to W3");
        double w1 = all.get(0).best().get().totalDeltaV();
        assertTrue(w1 <= 1.01 * 11.3065 + 1, "W1: " + w1);
        for (DepartureWindows.Part p : all.get(1).parts()) {
            double cost = p.cheapest().orElseThrow().totalDeltaV();
            assertTrue(cost <= 1.05 * 3856.6888 + 1, "W2: " + p);
        }
        double w2 = all.get(1).best().get().totalDeltaV();
        assertTrue(w2 <= 1.01 * 3856.6888 + 1, "W2: " + w2);
        double w3 = all.get(2).best().get().totalDeltaV();
        assertTrue(w3 <= 1.01 * 10.17 + 1, "W3: " + w3);
    }

    /** 300 at full effort: both directions of radius, any inclination, all bodies, offsets. */
    @Test
    void randomRequests() {
        T.Failures bad = new T.Failures();
        T.Worst arrival = new T.Worst("arrival / limit");
        T.Worst slow = new T.Worst("slowest request, s, not alone on the machine");
        Meet.Excess excess = new Meet.Excess();
        int n = T.count(300);
        int none = 0;
        for (int i = 0; i < n; i++) {
            Random g = T.rng("rendezvous", i);
            Meet.Request r;
            do {
                r = Meet.random(g, i, i % 8 == 7 ? 33.9 : 12);
            } while (Meet.outside(r) != null);
            // One in three is hidden behind a target that offers only segment and at.
            Bare bare = i % 3 == 0 ? new Bare(r.target()) : null;
            Meet.Request asked = bare == null ? r
                : new Meet.Request(r.name(), r.craft(), bare, r.targetNow(), r.q(), r.shorter());
            long began = System.nanoTime();
            DepartureWindows w = Meet.PLANNER.rendezvous(asked.craft(), asked.target(), asked.q());
            slow.add((System.nanoTime() - began) / 1e9, asked::toString);
            if (bare != null) {
                bad.require(bare.bounds.get() == 0 && bare.early.get() == 0, () -> "R8: asked the target for "
                    + bare.bounds + " bounds, and " + bare.early + " times before its start: " + asked);
            }
            Meet.check(r, w, bad, arrival);
            Meet.cheap(r, w, Meet.reference(r, w, Meet.FINENESS), bad, excess);
            none += (int) w.parts().stream().filter(p -> p.cheapest().isEmpty()).count();
        }
        T.report("rendezvous.txt", n + " requests, " + none + " parts without a transfer\n" + arrival + "\n"
            + excess.part() + "\n" + excess.best() + "\n" + slow);
        bad.check("random rendezvous");
    }

    private static final Craft CRAFT = new Craft(T.EARTH, T.SMALL, new FlightState(0, Meet.circle(6771000, 0), 200));
    private static final StateVector AHEAD = Meet.circle(6791000, 10);

    private static RendezvousRequest day(int parts, double x, double y, double z) {
        return new RendezvousRequest(600 * T.S, 600 * T.S + T.DAY, parts, 3 * T.HOUR, 6471008.8, T.v(x, y, z));
    }

    private static Trajectory ahead(long start) {
        return new KeplerCoast(T.CATALOG, T.astro(T.EARTH, start, Draw.coast(T.EARTH, 0, AHEAD, start)), false);
    }

    private static DepartureWindows ask(Trajectory target, RendezvousRequest q, T.Failures bad) {
        Meet.Request r = new Meet.Request("special", CRAFT, target, AHEAD, q, 0);
        DepartureWindows w = Meet.PLANNER.rendezvous(CRAFT, target, q);
        Meet.check(r, w, bad, new T.Worst("arrival"));
        if (target instanceof Bare b) {
            bad.require(b.bounds.get() == 0 && b.early.get() == 0, () -> "R8: asked for " + b.bounds + " bounds, and "
                + b.early + " times before the start");
        }
        return w;
    }

    /** The answer depends on the target's states, not on what kind of trajectory it is. */
    @Test
    void theKindOfTargetDoesNotMatter() {
        T.Failures bad = new T.Failures();
        RendezvousRequest q = day(3, 0, 0, 100);
        DepartureWindows coast = ask(ahead(0), q, bad);
        DepartureWindows bare = ask(new Bare(ahead(0)), q, bad);
        DepartureWindows powered = ask(new PoweredTrajectory(T.CATALOG, T.EARTH, T.SMALL, new FlightState(0, AHEAD, 9),
            List.of(), false), q, bad);
        bad.check("kinds of target");
        assertEquals(coast, bare);
        assertEquals(coast, powered);
        assertTrue(coast.best().orElseThrow().totalDeltaV() <= 1.01 * 11.3065 + 1.1, "cost " + coast.best());
    }

    /** Burning, failing, starting late, passing to another body: items 1 to 5 hold of all that is returned. */
    @Test
    void unusualTargets() {
        T.Failures bad = new T.Failures();
        List<String> found = new ArrayList<>();
        Burn[] burns = {new Burn(2 * T.HOUR, 2 * T.HOUR + 9 * T.S, 1, T.v(0, 0, 1), T.v(0, 0.1, 0)),
            new Burn(9 * T.HOUR, 9 * T.HOUR + 900 * T.S, 0.02, T.v(0.6, 0.8, 0), Vector3.ZERO),
            new Burn(20 * T.HOUR, Long.MAX_VALUE, 0.001, T.v(1, 0, 0), T.v(0, 0, 1e-3))};
        Trajectory burning = new PoweredTrajectory(T.CATALOG, T.EARTH, T.SMALL, new FlightState(0, AHEAD, 200),
            List.of(burns), false);
        long middle = 12 * T.HOUR;
        Trajectory falling = new KeplerCoast(T.CATALOG, T.astro(T.EARTH, 0, T.state(3e7, 0, 0, 0, 1e-2, 0)), false);
        Trajectory[] targets = {burning, new Bare(burning), ahead(middle), new Bare(ahead(0), middle, Long.MAX_VALUE,
            Bare.End.NONE), new Bare(ahead(0), 0, middle, Bare.End.FAILS), new Bare(ahead(0), 0, middle,
            Bare.End.OTHER_BODY), new Bare(ahead(0), 5 * T.HOUR, 5 * T.HOUR + 1, Bare.End.FAILS), falling};
        for (Trajectory target : targets) {
            for (RendezvousRequest q : List.of(day(8, 0, 0, 0), day(1, -50, 20, 100), day(24, 0, 1000, 0))) {
                DepartureWindows w = ask(target, q, bad);
                found.add(w.parts().stream().filter(p -> p.cheapest().isPresent()).count() + " of " + q.parts());
            }
        }
        T.report("unusual-targets.txt", "parts with a transfer: " + found);
        bad.check("unusual targets");
    }

    /** No state about the craft's body at any possible arrival: every part, and no transfer. */
    @Test
    void nothingToMeet() {
        T.Failures bad = new T.Failures();
        RendezvousRequest q = day(5, 0, 0, 0);
        List<Trajectory> targets = List.of(
            new KeplerCoast(T.CATALOG, T.astro(T.MOON, 0, T.state(2e6, 0, 0, 0, 1500, 0)), false),
            BodyTrajectories.of(T.CATALOG, T.EARTH), new Bare(ahead(0), 0, 1, Bare.End.OTHER_BODY),
            new Bare(ahead(0), 0, 1, Bare.End.FAILS), ahead(q.latest() + q.longestFlight() + 1),
            new Bare(ahead(0), Long.MAX_VALUE, Long.MAX_VALUE, Bare.End.NONE));
        for (Trajectory target : targets) {
            DepartureWindows w = ask(target, q, bad);
            bad.require(w.parts().stream().allMatch(p -> p.cheapest().isEmpty()) && w.best().isEmpty(),
                () -> "R8: a transfer to nothing: " + w);
        }
        // A craft that has no state after its own instant.
        Craft falling = new Craft(T.EARTH, T.SMALL, new FlightState(0, T.state(7e6, 0, 0, 0, 0, 0), 200));
        DepartureWindows w = Meet.PLANNER.rendezvous(falling, ahead(0), q);
        bad.require(w.parts().size() == 5 && w.best().isEmpty(), () -> "R8: from a craft without a state: " + w);
        bad.check("nothing to meet");
    }

    /** A lowest distance that forbids the direct way: transfers keep it or are missing. */
    @Test
    void lowestDistance() {
        T.Failures bad = new T.Failures();
        Craft craft = new Craft(T.EARTH, T.LARGE, new FlightState(0, Meet.circle(8e6, 0), 1000));
        for (double low : new double[] {0, 7.5e6, 7.9e6, 7.99999e6, 8e6, 8.5e6, 4e7}) {
            for (double angle : new double[] {30, 120, 200, 300}) {
                Meet.Request r = Meet.request("low " + low, craft, Meet.circle(8.2e6, angle), new RendezvousRequest(0,
                    5 * T.HOUR, 3, 8 * T.HOUR, low, Vector3.ZERO));
                DepartureWindows w = Meet.PLANNER.rendezvous(r.craft(), r.target(), r.q());
                Meet.check(r, w, bad, new T.Worst("arrival"));
                if (Meet.outside(r) == null) {
                    Meet.cheap(r, w, Meet.reference(r, w, Meet.FINENESS), bad, new Meet.Excess());
                }
            }
        }
        bad.check("lowest distance");
    }

    /** Requests outside the search range still give parts and only true transfers. */
    @Test
    void outsideTheSearchRange() {
        T.Failures bad = new T.Failures();
        T.Worst arrival = new T.Worst("arrival / limit");
        StateVector away = T.state(7e6, 0, 0, 0, 12000, 500);
        StateVector steep = T.state(7e6, 0, 0, 7000, 900, 0);
        List<StateVector> states = List.of(Meet.circle(7e6, 0), Meet.circle(7.3e6, 100), away, steep);
        for (StateVector a : states) {
            for (StateVector b : states) {
                Craft craft = new Craft(T.EARTH, T.SMALL, new FlightState(5, a, 200));
                for (RendezvousRequest q : List.of(
                    new RendezvousRequest(5, 6, 1, 1, 0, Vector3.ZERO),
                    new RendezvousRequest(5, 1005, 1000, 1000 * T.S, 0, Vector3.ZERO),
                    new RendezvousRequest(5, 5 + T.HOUR, 7, 60 * T.S, 6.5e6, T.v(1, 2, 3)),
                    new RendezvousRequest(T.DAY, 2 * T.DAY, 3, 6 * T.HOUR, 1e5, T.v(1e5, 0, 0)))) {
                    Meet.Request r = Meet.request("outside", craft, b, q);
                    Meet.check(r, Meet.PLANNER.rendezvous(craft, r.target(), q), bad, arrival);
                }
            }
        }
        bad.check("requests outside the search range");
    }

    /** {@code best} on windows made by hand: the cheapest, the earliest if equal, empty if there is none. */
    @Test
    void bestOfParts() {
        Transfer a = new Transfer(T.EARTH, 1, 9, 0, List.of(), 5);
        Transfer b = new Transfer(T.EARTH, 12, 19, 1, List.of(), 4);
        Transfer c = new Transfer(T.EARTH, 22, 29, 2, List.of(), 4);
        DepartureWindows.Part[] p = {new DepartureWindows.Part(0, 10, Optional.of(a)),
            new DepartureWindows.Part(10, 20, Optional.of(b)), new DepartureWindows.Part(20, 30, Optional.of(c)),
            new DepartureWindows.Part(30, 40, Optional.empty())};
        assertEquals(Optional.of(b), new DepartureWindows(T.EARTH, List.of(p)).best());
        assertEquals(Optional.of(a), new DepartureWindows(T.EARTH, List.of(p[0], p[3])).best());
        assertEquals(Optional.empty(), new DepartureWindows(T.EARTH, List.of(p[3])).best());
        assertEquals(Optional.empty(), new DepartureWindows(T.EARTH, List.of()).best());
    }
}
