package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.ManoeuvrePlan;
import spacemod.plan.PlanResult;

/** Acceptance criteria 1 and 2: R2 to R4 on random plans about the Earth, the Moon and the Sun. */
class PlanTest {
    /** Beyond this part of R3's limits, rounding the state after a burn to doubles decides, not the planner. */
    static final double ROUNDING = 0.1;

    @ParameterizedTest
    @ValueSource(strings = {"spacemod:earth", "spacemod:moon", "spacemod:sun"})
    void oneBurnAnywhereInTheRange(String body) {
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        T.Worst integrated = new T.Worst("integrated, part of the limit");
        int n = T.count(4000);
        T.parallel(n, i -> {
            Random g = T.rng("one " + body, i);
            Draw.Case c;
            do {
                c = Draw.one(g, body);
            } while (c == null);
            ManoeuvrePlan plan = Plans.plan(c.craft(), c.nodes(), true, bad, margins);
            if (plan != null && i % 20 == 0) {
                Plans.integrate(c.craft(), c.nodes(), plan, bad, integrated);
            }
        });
        // A copy of the prediction would pass R2's limits and hide the error that it is there to show. One burn may
        // well hit the path to the last bit, above all about the Sun, where that bit is large; most cannot.
        bad.require(body.equals(T.SUN) || 2 * margins.copied.get() <= margins.missed.get() + 10,
            () -> "R2: intended equals predicted in " + margins.copied + " of " + margins.missed + " burns that miss");
        T.report("one-burn-" + body.substring(9) + ".txt", margins + integrated.toString());
        bad.check("one burn about " + body);
    }

    @ParameterizedTest
    @ValueSource(strings = {"spacemod:earth", "spacemod:moon", "spacemod:sun"})
    void severalBurnsUpToFortyOrbitsApart(String body) {
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        T.Worst integrated = new T.Worst("integrated, part of the limit");
        T.Worst rounded = new T.Worst("effect of rounding alone, part of the limit");
        java.util.concurrent.atomic.AtomicInteger open = new java.util.concurrent.atomic.AtomicInteger();
        T.parallel(T.count(1000), i -> {
            Random g = T.rng("several " + body, i);
            Draw.Case c;
            do {
                c = Draw.several(g, body, 2 + g.nextInt(4));
            } while (c == null);
            double floor = 0;
            for (int k = 0; k < c.nodes().size(); k++) {
                floor = Math.max(floor, Range.rounding(c.ideal(), k));
            }
            Draw.Case one = c;
            rounded.add(floor, one::toString);
            boolean must = floor <= ROUNDING;
            if (!must) {
                open.incrementAndGet();
            }
            ManoeuvrePlan plan = Plans.plan(c.craft(), c.nodes(), must, bad, margins);
            if (plan != null && i % 20 == 0) {
                Plans.integrate(c.craft(), c.nodes(), plan, bad, integrated);
            }
        });
        T.report("several-burns-" + body.substring(9) + ".txt", margins + integrated.toString() + "\n" + rounded
            + "\nplans free to fail: " + open);
        bad.check("several burns about " + body);
    }

    /** A large burn, then tiny ones after 40 orbits each: errors must not add up. */
    @ParameterizedTest
    @ValueSource(strings = {"spacemod:earth", "spacemod:sun"})
    void tinyBurnsFortyOrbitsAfterALargeOne(String body) {
        double mu = T.mu(body);
        double r = body.equals(T.EARTH) ? 6771000 : 149_597_870_700.0;
        double speed = Math.sqrt(mu / r);
        Craft craft = new Craft(body, body.equals(T.EARTH) ? T.LARGE : new spacemod.flight.Propulsion(5000, 200000, 9000),
            T.flight(1000 * T.S, T.state(r, 0, 0, 0, 0.6 * speed, 0.8 * speed), T.LARGE_PROPELLANT));
        T.Failures bad = new T.Failures();
        double[][] tiny = {{0.01, 0, 0}, {0, -0.02, 0}, {0, 0, 0.0101}, {-0.05, 0.03, 0.02}};
        for (double large : new double[] {0.2, -0.08}) {
            long t = 2000 * T.S;
            List<ManoeuvreNode> nodes = new ArrayList<>(List.of(Plans.node(t, large * speed, 0, 0)));
            for (double[] d : tiny) {
                Ideal soFar = new Ideal(craft, nodes);
                t += (long) (39.95e6 * soFar.arcs.get(nodes.size()).period.value());
                nodes.add(Plans.node(t, d[0], d[1], d[2]));
            }
            String outside = Range.outside(craft, new Ideal(craft, nodes));
            assertEquals(null, outside, "suite defect");
            Plans.plan(craft, nodes, true, bad, new Plans.Margins());
        }
        bad.check("tiny burns");
    }

    private static final Craft PLACEHOLDER = new Craft(T.EARTH, T.SMALL,
        T.flight(0, T.state(6771000, 0, 0, 0, 7672.6, 0), T.SMALL_PROPELLANT));

    @Test
    void noNodesNoBurns() {
        T.Failures bad = new T.Failures();
        Plans.plan(PLACEHOLDER, List.of(), true, bad, new Plans.Margins());
        Plans.plan(PLACEHOLDER, List.of(Plans.node(0, 0, 0, 0)), true, bad, new Plans.Margins());
        Plans.plan(PLACEHOLDER, List.of(Plans.node(5, 0.0009, 0, 0), Plans.node(6, 0, 0, -0.00099)), true, bad,
            new Plans.Margins());
        bad.check("plans without burns");
    }

    /** Nodes below 0.001 m/s are absent: from the burns, the intended path, the times and the failures. */
    @Test
    void tinyNodesAreAbsent() {
        T.Failures bad = new T.Failures();
        ManoeuvreNode real = Plans.node(600 * T.S, 12, -3, 5);
        ManoeuvreNode later = Plans.node(4000 * T.S, 0, 0, -9);
        List<ManoeuvreNode> all = List.of(Plans.node(0, 0.0009, 0, 0), Plans.node(600 * T.S - 1, 0, 0.0005, 0.0005),
            real, Plans.node(600 * T.S + 1, 0, 0, 0), later, Plans.node(4000 * T.S + 1, 0.0007, 0.0007, 0));
        ManoeuvrePlan with = Plans.plan(PLACEHOLDER, all, true, bad, new Plans.Margins());
        ManoeuvrePlan without = Plans.plan(PLACEHOLDER, List.of(real, later), true, bad, new Plans.Margins());
        bad.check("plans with tiny nodes");
        assertEquals(without.burns(), with.burns(), "tiny nodes change the burns");

        // Where the path has no state, a tiny node is absent too.
        Craft falling = new Craft(T.EARTH, T.SMALL, T.flight(0, T.state(7e6, 0, 0, -100, 0, 0), 200));
        PlanResult r = Plans.PLANNER.plan(falling, List.of(Plans.node(T.DAY, 0, 0.0005, 0)));
        assertInstanceOf(PlanResult.Success.class, r);
        assertTrue(((PlanResult.Success) r).plan().burns().isEmpty());
        // And a failing node keeps its place in the caller's list.
        PlanResult.Failure f = assertInstanceOf(PlanResult.Failure.class, Plans.PLANNER.plan(PLACEHOLDER,
            List.of(Plans.node(1, 0, 0, 0), Plans.node(2, 0, 0, 0), Plans.node(600 * T.S, 5000, 0, 0))));
        assertEquals(2, f.node());
    }

    /** {@code between} and {@code inertial} against the node axes in exact arithmetic. */
    @Test
    void nodeAxes() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(20000), i -> {
            Random g = T.rng("axes", i);
            double r = T.log(g, 1e5, 1e12);
            double v = T.log(g, 1, 1e5);
            Vector3 up = T.randomUnit(g);
            StateVector s = new StateVector(up.scale(r), g.nextInt(4) == 0
                ? T.unit(up.plus(T.randomAcross(g, up).scale(T.log(g, 1e-3, 1)))).scale(v) : T.randomUnit(g).scale(v));
            Vector3 dv = T.randomUnit(g).scale(T.log(g, 1e-3, 1e4));
            Big[][] axes = Ideal.axes(Ideal.state(s));
            double narrow = T.unit(s.position()).cross(T.unit(s.velocity())).norm();
            double limit = 1e-14 * (dv.norm() + v) / Math.max(narrow, 1e-6);
            Vector3 got = new ManoeuvreNode(1, dv).inertial(s);
            double off = Transfers.apart(Ideal.turned(axes, dv), got);
            bad.require(off <= limit, () -> "inertial is " + off + " m/s off: " + dv + " at " + s);
            Vector3 after = s.velocity().plus(dv);
            ManoeuvreNode n = ManoeuvreNode.between(77, s, after);
            Big[] change = Orbit.minus(Ideal.big(after), Ideal.big(s.velocity()));
            double back = Transfers.apart(Ideal.turned(axes, n.deltaV()), change[0].signum() == 0
                && change[1].signum() == 0 && change[2].signum() == 0 ? Ideal.big(Vector3.ZERO) : change);
            bad.require(n.time() == 77 && back <= limit, () -> "between is " + back + " m/s off: " + n + " at " + s
                + " to " + after);
        });
        // On a circular orbit, radial points away from the body.
        Vector3 out = new ManoeuvreNode(0, T.v(1, 2, 3)).inertial(T.state(7e6, 0, 0, 0, 7500, 0));
        assertTrue(T.distance(out, T.v(3, 1, 2)) < 1e-14, "axes: " + out);
        bad.check("node axes");
    }
}
