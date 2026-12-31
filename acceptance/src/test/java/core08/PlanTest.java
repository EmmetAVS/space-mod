package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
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
        T.Worst sensitive = new T.Worst("arrival sensitivity, m");
        T.parallel(T.count(1000), i -> {
            Random g = T.rng("several " + body, i);
            Draw.Case c;
            do {
                c = Draw.several(g, body, 2 + g.nextInt(4));
            } while (c == null);
            sensitive.add(Range.mostSensitive(c.ideal()), c::toString);
            ManoeuvrePlan plan = Plans.plan(c.craft(), c.nodes(), true, bad, margins);
            if (plan != null && i % 20 == 0) {
                Plans.integrate(c.craft(), c.nodes(), plan, bad, integrated);
            }
        });
        T.report("several-burns-" + body.substring(9) + ".txt", margins + integrated.toString() + "\n" + sensitive);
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

    /** R2: tiny nodes get a burn each, or the plan is the one without them; below 1e-9 m/s never. */
    @Test
    void tinyNodes() {
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        ManoeuvreNode real = Plans.node(600 * T.S, 12, -3, 5);
        ManoeuvreNode later = Plans.node(4000 * T.S, 0, 0, -9);
        List<ManoeuvreNode> all = List.of(Plans.node(0, 0.0009, 0, 0), Plans.node(600 * T.S - 1, 0, 0.0005, 0.0005),
            real, Plans.node(600 * T.S + 1, 0, 0, 0), later, Plans.node(4000 * T.S + 1, 0.0007, 0.0007, 0));
        Plans.plan(PLACEHOLDER, all, true, bad, margins);
        for (double dv : new double[] {0, 1e-12, 0.999e-9, 1e-9, 1e-7, 1e-4, 0.000999999, 0.001, 0.0010001}) {
            Plans.plan(PLACEHOLDER, List.of(Plans.node(600 * T.S, dv, 0, 0)), false, bad, margins);
            Plans.plan(PLACEHOLDER, List.of(real, Plans.node(2000 * T.S, 0, dv, 0), later), true, bad, margins);
        }

        // Where the path has no state, a tiny node cannot have a burn and is left out.
        Craft falling = new Craft(T.EARTH, T.SMALL, T.flight(0, T.state(7e6, 0, 0, -100, 0, 0), 200));
        PlanResult r = Plans.PLANNER.plan(falling, List.of(Plans.node(T.DAY, 0, 0.0005, 0)));
        assertInstanceOf(PlanResult.Success.class, r);
        assertTrue(((PlanResult.Success) r).plan().burns().isEmpty());
        // And a failing node keeps its place in the caller's list.
        PlanResult.Failure f = assertInstanceOf(PlanResult.Failure.class, Plans.PLANNER.plan(PLACEHOLDER,
            List.of(Plans.node(1, 0, 0, 0), Plans.node(2, 1e-5, 0, 0), Plans.node(600 * T.S, 5000, 0, 0))));
        assertEquals(2, f.node());
        bad.check("tiny nodes");
    }

    /**
     * Random plans with nodes below 0.001 m/s among them: between, before and after the others, a microsecond
     * from one, and up to 40 orbits later. R4 requires a success for the others, whatever becomes of the tiny ones.
     */
    @ParameterizedTest
    @ValueSource(strings = {"spacemod:earth", "spacemod:moon", "spacemod:sun"})
    void tinyNodesAmongOthers(String body) {
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        T.Worst integrated = new T.Worst("integrated, part of the limit");
        T.parallel(T.count(1000), i -> {
            Random g = T.rng("among " + body, i);
            Draw.Case c;
            do {
                c = g.nextInt(3) == 0 ? Draw.one(g, body) : Draw.several(g, body, 2 + g.nextInt(3));
            } while (c == null);
            List<ManoeuvreNode> nodes = withTiny(g, c);
            ManoeuvrePlan plan = Plans.plan(c.craft(), nodes, true, bad, margins);
            if (plan != null && i % 20 == 0) {
                Plans.integrate(c.craft(), nodes, plan, bad, integrated);
            }
        });
        T.report("tiny-among-" + body.substring(9) + ".txt", margins + integrated.toString());
        bad.check("tiny nodes among others about " + body);
    }

    static List<ManoeuvreNode> withTiny(Random g, Draw.Case c) {
        TreeMap<Long, ManoeuvreNode> nodes = new TreeMap<>();
        c.nodes().forEach(n -> nodes.put(n.time(), n));
        long first = c.craft().state().time();
        int added = 1 + g.nextInt(3);
        for (int tries = 0; added > 0 && tries < 50; tries++) {
            ManoeuvreNode next = c.nodes().get(g.nextInt(c.nodes().size()));
            double period = Range.periodScale(c.craft().state().state().position().norm(), T.mu(c.craft().body()));
            long t = switch (g.nextInt(6)) {
                case 0 -> next.time() + 1;
                case 1 -> next.time() - 1;
                case 2 -> first + (long) (g.nextDouble() * (next.time() - first));
                case 3 -> next.time() + (long) (1e6 * period * 40 * g.nextDouble());
                case 4 -> first;
                default -> next.time() + (long) (1e6 * period * g.nextDouble());
            };
            if (t >= first && !nodes.containsKey(t)) {
                double size = g.nextInt(8) == 0 ? T.log(g, 1e-12, 1e-9) : T.log(g, 1.001e-9, 0.999e-3);
                nodes.put(t, new ManoeuvreNode(t, T.randomUnit(g).scale(size)));
                added--;
            }
        }
        return List.copyOf(nodes.values());
    }

    /** A tiny node on its own, on any path of R4's range: what becomes of it is counted, and R3 holds. */
    @Test
    void oneTinyNode() {
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        T.parallel(T.count(2000), i -> {
            Random g = T.rng("alone", i);
            Draw.Case c;
            do {
                c = Draw.one(g, T.BODIES[i % 3]);
            } while (c == null);
            ManoeuvreNode n = new ManoeuvreNode(c.nodes().get(0).time(),
                T.randomUnit(g).scale(T.log(g, 1.001e-9, 0.999e-3)));
            Plans.plan(c.craft(), List.of(n), true, bad, margins);
        });
        T.report("tiny-alone.txt", margins.toString());
        bad.check("one tiny node");
    }

    /**
     * R4 beyond CORE-06's range: close to the Sun, where speeds pass 99 km/s, and farther than 9.9e11 m. A
     * success is required and must meet R3; {@code accuracyGuaranteed} is not.
     */
    @ParameterizedTest
    @ValueSource(strings = {"fast spacemod:sun", "far spacemod:sun", "far spacemod:earth", "far spacemod:moon"})
    void oneBurnFastOrFar(String kind) {
        boolean fast = kind.startsWith("fast");
        String body = kind.substring(4).trim();
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        T.parallel(T.count(fast ? 2000 : 500), i -> {
            Random g = T.rng("beyond " + kind, i);
            Draw.Case c = null;
            for (int tries = 0; c == null && tries < 20_000; tries++) {
                c = Draw.beyond(g, body, fast);
            }
            if (c == null) {
                bad.add("suite defect: no case " + kind);
                return;
            }
            Plans.plan(c.craft(), c.nodes(), true, bad, margins);
        });
        T.report("beyond-" + kind.substring(0, 4).trim() + "-" + body.substring(9) + ".txt", margins.toString());
        bad.check("one burn " + kind);
    }

    /** The same for several burns. */
    @ParameterizedTest
    @ValueSource(strings = {"fast spacemod:sun", "far spacemod:sun", "far spacemod:earth"})
    void severalBurnsFastOrFar(String kind) {
        boolean fast = kind.startsWith("fast");
        String body = kind.substring(4).trim();
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        T.parallel(T.count(300), i -> {
            Random g = T.rng("several " + kind, i);
            Draw.Case c = null;
            for (int tries = 0; c == null && tries < 2000; tries++) {
                double r = fast ? T.log(g, 1.1 * Draw.lowest(T.mu(body)), 1.3e10) : T.log(g, 1.0e12, 1.0e13);
                c = Draw.several(g, body, 2 + g.nextInt(3), r);
            }
            if (c == null) {
                bad.add("suite defect: no case " + kind);
                return;
            }
            Plans.plan(c.craft(), c.nodes(), true, bad, margins);
        });
        T.report("beyond-several-" + kind.substring(0, 4).trim() + "-" + body.substring(9) + ".txt",
            margins.toString());
        bad.check("several burns " + kind);
    }

    /**
     * Chains on very elongated paths with coasts of years, inside R4's limit on arrival sensitivity and often close
     * under it: success is required.
     */
    @ParameterizedTest
    @ValueSource(strings = {"spacemod:sun", "spacemod:earth", "spacemod:moon"})
    void chainsOnVeryElongatedPaths(String body) {
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        T.Worst integrated = new T.Worst("integrated, part of the limit");
        T.Worst sensitive = new T.Worst("arrival sensitivity, m");
        T.Worst years = new T.Worst("years from the first node to the last");
        AtomicInteger near = new AtomicInteger();
        AtomicInteger decade = new AtomicInteger();
        AtomicInteger chains = new AtomicInteger();
        T.parallel(T.count(body.equals(T.SUN) ? 4000 : 1000), i -> {
            Random g = T.rng("elongated " + body, i);
            int count = g.nextInt(4) == 0 ? 6 + g.nextInt(3) : 2 + g.nextInt(4);
            Draw.Case c = null;
            for (int tries = 0; c == null && tries < 200; tries++) {
                c = Draw.elongated(g, body, count, 0, Range.MOST_SENSITIVITY);
            }
            if (c == null) {
                bad.add("suite defect: no elongated chain about " + body);
                return;
            }
            double most = Range.mostSensitive(c.ideal());
            double span = (c.nodes().get(c.nodes().size() - 1).time() - c.nodes().get(0).time()) / 1e6 / Draw.YEAR;
            chains.incrementAndGet();
            sensitive.add(most, c::toString);
            years.add(span, c::toString);
            if (most > 50) {
                near.incrementAndGet();
            }
            if (span > 10) {
                decade.incrementAndGet();
            }
            ManoeuvrePlan plan = Plans.plan(c.craft(), c.nodes(), true, bad, margins);
            if (plan != null && i % 50 == 0) {
                Plans.integrate(c.craft(), c.nodes(), plan, bad, integrated);
            }
        });
        T.report("elongated-" + body.substring(9) + ".txt", margins + integrated.toString() + "\n" + sensitive + "\n"
            + years + "\nchains " + chains + ", above 50 m " + near + ", longer than 10 years " + decade);
        bad.check("elongated chains about " + body);
        // Not vacuous: the chains last for years and, about the Sun and the Earth, which acceptance item 2 names,
        // reach near the limit. About the Moon few drawn paths do: 2 of 100.
        assertTrue(10 * decade.get() >= chains.get() && (body.equals(T.MOON) || 10 * near.get() >= chains.get()),
            "suite defect: " + near + " near the limit and " + decade + " long of " + chains);
    }

    /** Past R4's limit on arrival sensitivity a planner may fail, but a success still meets R2 and R3. */
    @ParameterizedTest
    @ValueSource(strings = {"spacemod:sun", "spacemod:earth"})
    void chainsBeyondTheSensitivityLimit(String body) {
        T.Failures bad = new T.Failures();
        Plans.Margins margins = new Plans.Margins();
        AtomicInteger planned = new AtomicInteger();
        AtomicInteger chains = new AtomicInteger();
        T.parallel(T.count(300), i -> {
            Random g = T.rng("sensitive " + body, i);
            Draw.Case c = null;
            for (int tries = 0; c == null && tries < 500; tries++) {
                c = Draw.elongated(g, body, 2 + g.nextInt(3), Range.MOST_SENSITIVITY,
                    g.nextBoolean() ? 1000 : 1e5);
            }
            if (c == null) {
                return;
            }
            chains.incrementAndGet();
            if (Plans.plan(c.craft(), c.nodes(), false, bad, margins) != null) {
                planned.incrementAndGet();
            }
        });
        T.report("sensitive-" + body.substring(9) + ".txt", margins + "planned " + planned + " of " + chains);
        bad.check("chains beyond the sensitivity limit about " + body);
        assertTrue(2 * chains.get() >= T.count(300), "suite defect: only " + chains + " chains");
    }

    private static Craft sunCraft(double... s) {
        return new Craft(T.SUN, new spacemod.flight.Propulsion(5000, 200000, 30000),
            T.flight(1000 * T.S, T.state(s[0], s[1], s[2], s[3], s[4], s[5]), 15000));
    }

    /**
     * The inputs of findings F7 to F9 of report R004. F7 is inside R4's table. F8 and F9 are past the limit on
     * arrival sensitivity, at 175 m and 677 m by the cause review's independent 50-digit propagator, which checks
     * the suite's measure.
     */
    @Test
    void reportedLongChains() {
        T.Failures bad = new T.Failures();
        Craft seven = sunCraft(4.2508423705041444E8, 2.5116000311263987E8, -5.749381878944501E8, 245800.93128561307,
            401541.21152176935, 357146.5552314012);
        List<ManoeuvreNode> f7 = List.of(
            Plans.node(50570963452498L, -0.5567893290311972, 6.2084237113089436E-12, -1.0484299563810757E-11),
            Plans.node(833726937412328L, -2.350531485776017, -0.4016862209755707, 0.6908115762079895),
            Plans.node(1588701230784623L, 3.8857082311765705, 1.3595134916243206E-12, 9.971662485473712E-13),
            Plans.node(2423634497589599L, 1.5052561389297132, 0.4971708302789267, -0.04840998174143896),
            Plans.node(3386730142019871L, 12.65638297948297, 4.652159000365346E-12, -8.041050491381364E-12),
            Plans.node(4288782764115444L, -1.6627299330294716, 9.373404570640836E-12, 7.288661370809264E-12),
            Plans.node(5292291093292542L, -0.03792345416179464, -0.012033414418245443, 0.028644268742362214));
        assertEquals(null, Range.outside(seven, new Ideal(seven, f7)), "suite defect: F7");
        Plans.plan(seven, f7, true, bad, new Plans.Margins());

        Craft eight = sunCraft(-8.071251851559409E8, 3.7283581992866987E8, 5.513620156445289E8, -248100.83507155257,
            -432466.8704178836, -70750.77918567178);
        List<ManoeuvreNode> f8 = List.of(
            Plans.node(6637281456L, 15.518956220357579, -1.10031218942389E-11, -6.316384298320969E-13),
            Plans.node(1363233961337000L, -0.010184776669583907, 0.0032971478868988637, -0.0029729336384865667));
        assertEquals(175, Range.mostSensitive(new Ideal(eight, f8)), 2, "suite defect: F8's sensitivity");
        Plans.plan(eight, f8, false, bad, new Plans.Margins());

        Craft nine = sunCraft(-9.37838236600112E8, 9.678707807930154E7, 1.711803953984397E8, -92564.07108787641,
            -453116.5224291285, -250930.02540525325);
        List<ManoeuvreNode> f9 = List.of(
            Plans.node(2866656785L, 0.8405014440764035, -0.06905688559085656, -0.3359610288370077),
            Plans.node(2876018320106093L, 0.0022938857001079636, 0.05960146065775995, -0.007076220997881384));
        assertEquals(677, Range.mostSensitive(new Ideal(nine, f9)), 7, "suite defect: F9's sensitivity");
        Plans.plan(nine, f9, false, bad, new Plans.Margins());
        bad.check("the chains of report R004");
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
