package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.PlanFailure;
import spacemod.plan.PlanResult;

/** Acceptance criterion 3: R5. */
class FailureTest {
    private static final double SPEED = Math.sqrt(T.mu(T.EARTH) / 7e6);

    private static Craft craft(Propulsion e, double propellant, double... s) {
        return new Craft(T.EARTH, e, T.flight(1000 * T.S, T.state(s[0], s[1], s[2], s[3], s[4], s[5]), propellant));
    }

    private static Craft circular(Propulsion e, double propellant) {
        return craft(e, propellant, 7e6, 0, 0, 0, SPEED, 0);
    }

    private static void fails(PlanFailure reason, int node, Craft craft, ManoeuvreNode... nodes) {
        PlanResult.Failure f = assertInstanceOf(PlanResult.Failure.class, Plans.PLANNER.plan(craft, List.of(nodes)),
            () -> "expected " + reason + ": " + Range.describe(craft, List.of(nodes)));
        assertEquals(reason, f.reason(), () -> f + ": " + Range.describe(craft, List.of(nodes)));
        assertEquals(node, f.node(), "the node's index in the list");
        assertEquals(craft.body(), f.body());
        assertNotNull(f.message());
    }

    @Test
    void noState() {
        long t = 1000 * T.S;
        // Falling straight down, or at rest: a coast has no state after its own instant...
        fails(PlanFailure.NO_STATE, 0, craft(T.SMALL, 200, 7e6, 0, 0, -10, 0, 0), Plans.node(t + 60 * T.S, 1, 0, 0));
        fails(PlanFailure.NO_STATE, 0, craft(T.SMALL, 200, 7e6, 0, 0, 0, 0, 0), Plans.node(t + 60 * T.S, 1, 0, 0));
        // ...and at it, no node axes. NO_STATE comes before the other two, which apply as well.
        fails(PlanFailure.NO_STATE, 0, craft(T.SMALL, 200, 7e6, 0, 0, -10, 0, 0), Plans.node(t, 1, 0, 0));
        fails(PlanFailure.NO_STATE, 0, craft(T.SMALL, 200, 7e6, 0, 0, 0, 0, 0), Plans.node(t, 1, 0, 0));
        fails(PlanFailure.NO_STATE, 0, craft(T.SMALL, 0, 7e6, 0, 0, 0, 0, 0), Plans.node(t, 1e5, 0, 0));
        // Past a passage closer than 1e-6 of the distance.
        Craft plunging = craft(T.SMALL, 200, 7e6, 0, 0, -1000, 1e-3, 0);
        fails(PlanFailure.NO_STATE, 0, plunging, Plans.node(t + 3000 * T.S, 1, 0, 0));
        fails(PlanFailure.NO_STATE, 1, plunging, Plans.node(t + 10 * T.S, 0.0001, 0, 0),
            Plans.node(t + 3000 * T.S, 1, 0, 0));
    }

    /** The first node leads into a plunge; the second is after it. */
    @Test
    void noStateAfterANode() {
        Craft c = circular(new Propulsion(5000, 400000, 9000), 15000);
        StateVector there = Draw.coast(T.EARTH, c.state().time(), c.state().state(), 1600 * T.S);
        Vector3 up = T.unit(there.position());
        Vector3 along = T.unit(there.velocity());
        ManoeuvreNode one = ManoeuvreNode.between(1600 * T.S, there, up.scale(0.5 * SPEED).plus(along.scale(5e-4 * SPEED)));
        ManoeuvreNode two = Plans.node(1600 * T.S + 6000 * T.S, 1, 0, 0);
        Ideal ideal = new Ideal(c, List.of(one, two));
        assertEquals(1, ideal.stateless, "suite defect");
        assertEquals(null, Range.outside(c, new Ideal(c, List.of(one))), "suite defect");
        fails(PlanFailure.NO_STATE, 1, c, one, two);
    }

    @Test
    void notEnoughPropellant() {
        long t = 1000 * T.S;
        // 200 of 1200 kg at 3000 m/s give 547 m/s.
        fails(PlanFailure.INSUFFICIENT_PROPELLANT, 0, circular(T.SMALL, 200), Plans.node(t + T.HOUR, 0, 620, 0));
        fails(PlanFailure.INSUFFICIENT_PROPELLANT, 0, circular(T.SMALL, 200), Plans.node(t + T.HOUR, 0, 548, 0));
        fails(PlanFailure.INSUFFICIENT_PROPELLANT, 0, circular(T.SMALL, 0), Plans.node(t + T.HOUR, 0.01, 0, 0));
        fails(PlanFailure.INSUFFICIENT_PROPELLANT, 0, circular(T.SMALL, 200), Plans.node(t + T.HOUR, 1e300, 0, 0));
        // It comes before NO_TIME.
        fails(PlanFailure.INSUFFICIENT_PROPELLANT, 0, circular(T.SMALL, 200), Plans.node(t, 620, 0, 0));
        // The first burn leaves too little for the second.
        fails(PlanFailure.INSUFFICIENT_PROPELLANT, 2, circular(T.SMALL, 200), Plans.node(t + 600 * T.S, 0, 300, 0),
            Plans.node(t + 601 * T.S, 0, 0, 0), Plans.node(t + T.HOUR, 0, 300, 0));
    }

    @Test
    void notEnoughTime() {
        long t = 1000 * T.S;
        // 400 m/s take 22 s.
        fails(PlanFailure.NO_TIME, 0, circular(T.SMALL, 200), Plans.node(t, 400, 0, 0));
        fails(PlanFailure.NO_TIME, 0, circular(T.SMALL, 200), Plans.node(t + 10 * T.S, 400, 0, 0));
        // The first burn, of 11.4 s, ends 5.6 s after its node, and the second needs as much before its own.
        fails(PlanFailure.NO_TIME, 1, circular(T.SMALL, 200), Plans.node(t + 600 * T.S, 0, 200, 0),
            Plans.node(t + 608 * T.S, 0, -200, 0));
        // The first failure in node order counts.
        fails(PlanFailure.NO_TIME, 1, circular(T.SMALL, 200), Plans.node(t + 600 * T.S, 0, 200, 0),
            Plans.node(t + 603 * T.S, 0, -200, 0), Plans.node(t + T.HOUR, 5000, 0, 0));
    }

    /** Burns far too long: a success must still meet R2 and R3, and the only other answer is NO_BURN_FOUND. */
    @Test
    void burnsFarTooLong() {
        T.Failures bad = new T.Failures();
        double r = 6771000;
        double v = Math.sqrt(T.mu(T.EARTH) / r);
        // Case W2 with 5,000 N instead of 200,000.
        Craft weak = new Craft(T.EARTH, new Propulsion(5000, 5000, 3400), T.flight(0, T.state(r, 0, 0, 0, v, 0), 15000));
        List<ManoeuvreNode> up = List.of(Plans.node(5 * T.HOUR, 2399.467840, 0, 0),
            Plans.node(5 * T.HOUR + 19044316206L, 1457.221004, 0, 0));
        tooLong(weak, up, bad);
        tooLong(weak, up.subList(0, 1), bad);
        AtomicInteger found = new AtomicInteger();
        int n = T.count(300);
        T.parallel(n, i -> {
            Random g = T.rng("long", i);
            Draw.Case c;
            do {
                c = Draw.one(g, T.BODIES[i % 3]);
            } while (c == null);
            // The same node, with an engine too weak for it: 0.7 to 50 rad.
            Propulsion e = c.craft().propulsion();
            double mass = e.dryMass() + c.craft().state().propellant();
            double dv = c.nodes().get(0).deltaV().norm();
            double scale = Orbit.timeScale(c.ideal().before.get(0).distance().value(), T.mu(c.craft().body()));
            double seconds = T.log(g, 0.7, 50) * scale;
            Propulsion slow = new Propulsion(e.dryMass(), Range.seconds(e, mass, dv) * e.maxThrust() / seconds,
                e.exhaustVelocity());
            long node = c.nodes().get(0).time();
            long wait = (long) (1.1e6 * seconds) + T.S;
            if (wait > 4e18) {
                return;
            }
            StateVector s = Draw.coast(c.craft().body(), c.craft().state().time(), c.craft().state().state(),
                Math.max(0, node - wait));
            if (s == null) {
                return;
            }
            Craft craft = new Craft(c.craft().body(), slow, T.flight(Math.max(0, node - wait), s,
                c.craft().state().propellant()));
            if (tooLong(craft, List.of(new ManoeuvreNode(Math.max(node, wait), c.nodes().get(0).deltaV())), bad)) {
                found.incrementAndGet();
            }
        });
        T.report("burns-too-long.txt", found + " of " + n + " burns of 0.7 to 50 rad were found");
        bad.check("long burns");
    }

    private static boolean tooLong(Craft craft, List<ManoeuvreNode> nodes, T.Failures bad) {
        return Plans.plan(craft, nodes, false, bad, new Plans.Margins()) != null;
    }

    /** Near R5's limits the reason is free, but a success is still a plan, and beyond them the reason is fixed. */
    @Test
    void nearTheLimits() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(3000), i -> {
            Random g = T.rng("near", i);
            Draw.Case c;
            do {
                c = Draw.one(g, T.BODIES[i % 3]);
            } while (c == null);
            Propulsion e = c.craft().propulsion();
            double dv = c.nodes().get(0).deltaV().norm();
            double x = dv / e.exhaustVelocity();
            double propellant = c.craft().state().propellant();
            if (g.nextBoolean()) {      // 0.8 to 1.2 times the propellant it needs
                propellant = e.dryMass() * Math.expm1(x) * (0.8 + 0.4 * g.nextDouble());
            }
            long node = c.nodes().get(0).time();
            long start = c.craft().state().time();
            if (g.nextBoolean()) {      // 0 to 1.5 times the time it needs
                start = node - (long) (1.5e6 * g.nextDouble() * Range.seconds(e, e.dryMass() + propellant, dv));
            }
            StateVector s = Draw.coast(c.craft().body(), c.craft().state().time(), c.craft().state().state(), start);
            if (s == null || start < 0) {
                return;
            }
            Plans.plan(new Craft(c.craft().body(), e, T.flight(start, s, propellant)), c.nodes(), false, bad,
                new Plans.Margins());
        });
        bad.check("nodes near R5's limits");
    }

    /** R2: with tiny nodes that get no burns, the failure is the second attempt's. */
    @Test
    void failuresWithTinyNodes() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(1000), i -> {
            Random g = T.rng("tiny failures", i);
            Draw.Case c;
            do {
                c = Draw.one(g, T.BODIES[i % 3]);
            } while (c == null);
            Propulsion e = c.craft().propulsion();
            ManoeuvreNode n = c.nodes().get(0);
            double dv = n.deltaV().norm();
            double propellant = c.craft().state().propellant();
            if (g.nextBoolean()) {      // 0.8 to 1.2 times the propellant it needs
                propellant = e.dryMass() * Math.expm1(dv / e.exhaustVelocity()) * (0.8 + 0.4 * g.nextDouble());
            }
            Craft craft = new Craft(c.craft().body(), e,
                T.flight(c.craft().state().time(), c.craft().state().state(), propellant));
            List<ManoeuvreNode> nodes = new ArrayList<>(PlanTest.withTiny(g, c));
            if (g.nextBoolean()) {      // a node that cannot be flown, after the others
                long last = nodes.get(nodes.size() - 1).time();
                nodes.add(new ManoeuvreNode(last + 1 + (g.nextBoolean() ? 0 : 3600 * T.S),
                    T.randomUnit(g).scale(g.nextBoolean() ? 1e7 : dv)));
            }
            Plans.plan(craft, nodes, false, bad, new Plans.Margins());
        });
        bad.check("failures with tiny nodes");
    }

    /** R5: an open path has a state however far it goes, so a node there never fails with NO_STATE. */
    @Test
    void longOpenPaths() {
        T.Failures bad = new T.Failures();
        double circular = Math.sqrt(T.mu(T.EARTH) / 7e6);
        Propulsion e = new Propulsion(1000, 20000, 3000);
        for (double speed : new double[] {1.42, 1.5, 2, 5, 30}) {
            Craft craft = new Craft(T.EARTH, e, T.flight(0, T.state(7e6, 0, 0, 0, speed * circular, 0), 200));
            for (long t : new long[] {T.DAY, 7 * T.DAY, 30 * T.DAY, 400 * T.DAY, 10_000 * T.DAY, 1_000_000 * T.DAY}) {
                Plans.plan(craft, List.of(Plans.node(t, 1, 0, 0)), false, bad, new Plans.Margins());
            }
            Plans.plan(craft, List.of(Plans.node(T.HOUR, 1, 0, 0), Plans.node(30 * T.DAY, 1, 0, 0)), false, bad,
                new Plans.Margins());
        }
        bad.check("nodes far out on open paths");
    }

    /** Whatever the numbers, a plan is a result and not an exception, and keeps R2, R3 and R5. */
    @Test
    void anyNumbersAtAll() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(2000), i -> {
            Random g = T.rng("wild", i);
            double r = T.log(g, 1e-3, 1e15);
            double v = g.nextInt(6) == 0 ? 0 : T.log(g, 1e-6, 1e9);
            Craft craft = new Craft(T.BODIES[g.nextInt(3)],
                new Propulsion(T.log(g, 1e-6, 1e12), T.log(g, 1e-9, 1e15), T.log(g, 1e-3, 1e9)),
                T.flight((long) T.log(g, 1, 1e17), new StateVector(T.randomUnit(g).scale(r), T.randomUnit(g).scale(v)),
                    g.nextInt(5) == 0 ? 0 : T.log(g, 1e-9, 1e12)));
            List<ManoeuvreNode> nodes = new ArrayList<>();
            long t = craft.state().time();
            for (int k = 0; k <= g.nextInt(3); k++) {
                t += g.nextInt(10) == 0 ? k : (long) T.log(g, 1, 1e17);
                nodes.add(new ManoeuvreNode(t, T.randomUnit(g).scale(T.log(g, 1e-4, g.nextBoolean() ? 1e3 : 1e12))));
            }
            Plans.plan(craft, nodes, false, bad, new Plans.Margins());
        });
        Craft c = circular(T.SMALL, 200);
        for (double dv : new double[] {1e-3, 1, 1e154, 1e300, Double.MAX_VALUE}) {
            for (long t : new long[] {1000 * T.S, 1000 * T.S + 1, 2000 * T.S, 1L << 62, Long.MAX_VALUE - 1, Long.MAX_VALUE}) {
                Plans.plan(c, List.of(Plans.node(t, dv, 0, 0)), false, bad, new Plans.Margins());
                Plans.plan(c, List.of(Plans.node(t, dv, -dv, dv)), false, bad, new Plans.Margins());
            }
        }
        bad.check("wild numbers");
    }
}
