package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.DepartureWindows;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.RendezvousRequest;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Trajectory;

/**
 * Acceptance criterion 8: R10. Run alone, with nothing else on the machine. The time limits of the tests only end
 * calls that never return: they leave room for a candidate that uses the whole of R10's ceilings.
 */
@Tag("performance")
class CostTest {
    private interface Job {
        void run();
    }

    private static double seconds(Job job) {
        long t = System.nanoTime();
        job.run();
        return (System.nanoTime() - t) / 1e9;
    }

    /** Slow calls are timed again, so that a pause of the machine does not count. */
    private static double least(Job job, double limit) {
        double s = seconds(job);
        for (int i = 0; i < 4 && s > limit; i++) {
            s = Math.min(s, seconds(job));
        }
        return s;
    }

    private static List<Draw.Case> cases(int n) {
        List<Draw.Case> all = new ArrayList<>();
        for (int i = 0; all.size() < n; i++) {
            Random g = T.rng("cost", i);
            String body = T.BODIES[i % 3];
            Draw.Case c = i % 2 == 0 ? Draw.one(g, body) : Draw.several(g, body, 5);
            if (c != null) {
                all.add(c);
            }
        }
        return all;
    }

    /** Elongated chains with arrival sensitivity above {@code least} and at most {@code most}. */
    private static List<Draw.Case> chains(int n, double least, double most) {
        List<Draw.Case> all = new ArrayList<>();
        for (int i = 0; all.size() < n && i < 500 * n; i++) {
            Random g = T.rng("cost elongated " + most, i);
            Draw.Case c = Draw.elongated(g, i % 3 == 2 ? T.EARTH : T.SUN, 2 + g.nextInt(7), least, most);
            if (c != null) {
                all.add(c);
            }
        }
        assertEquals(n, all.size(), "suite defect: elongated chains");
        return all;
    }

    @Test
    @Timeout(value = 180, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void plansInTheRange() {
        List<Draw.Case> all = new ArrayList<>(cases(T.count(1000)));
        all.addAll(chains(T.count(300), 0, Range.MOST_SENSITIVITY));
        all.stream().limit(60).forEach(c -> Plans.PLANNER.plan(c.craft(), c.nodes()));
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("seconds for each node");
        double sum = 0;
        for (Draw.Case c : all) {
            double s = least(() -> Plans.PLANNER.plan(c.craft(), c.nodes()), c.nodes().size()) / c.nodes().size();
            sum += s;
            worst.add(s, c::toString);
            bad.require(s <= 1, () -> "R10: " + s + " s for each node: " + c);
        }
        T.report("cost-plans.txt", "mean " + sum / all.size() + "\n" + worst);
        bad.check("cost of plans");
    }

    /** With tiny nodes, which may make R2 try twice, and beyond CORE-06's range. */
    @Test
    @Timeout(value = 180, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void plansWithTinyNodesAndBeyond() {
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("seconds over the ceiling");
        T.Worst each = new T.Worst("seconds for each node at or above 0.001 m/s");
        int done = 0;
        for (int i = 0; done < T.count(600); i++) {
            Random g = T.rng("cost tiny", i);
            String body = T.BODIES[i % 3];
            Draw.Case c = i % 4 == 0 ? Draw.beyond(g, i % 8 == 0 ? T.SUN : body, i % 8 == 0)
                : Draw.several(g, body, 4);
            if (c == null) {
                continue;
            }
            done++;
            List<ManoeuvreNode> nodes = i % 4 == 0 ? c.nodes() : PlanTest.withTiny(g, c);
            // R4's ceiling for each node in its range, and R10's for any node for each tiny one.
            double limit = c.nodes().size() + 30.0 * (nodes.size() - c.nodes().size());
            double s = least(() -> Plans.PLANNER.plan(c.craft(), nodes), limit);
            worst.add(s / limit, () -> Range.describe(c.craft(), nodes));
            each.add(s / c.nodes().size(), () -> Range.describe(c.craft(), nodes));
            bad.require(s <= limit, () -> "R10: " + s + " s, limit " + limit + ": " + Range.describe(c.craft(), nodes));
        }
        T.report("cost-plans-tiny.txt", worst + "\n" + each);
        bad.check("cost of plans with tiny nodes");
    }

    @Test
    @Timeout(value = 300, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void plansWhateverTheInput() {
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("seconds for each node");
        StateVector low = Meet.circle(6771000, 0);
        List<Craft> crafts = new ArrayList<>();
        List<ManoeuvreNode> nodes = new ArrayList<>();
        // Weak engines, years of burning, engines beyond any range, passages through the body.
        for (double thrust : new double[] {1e-6, 1e-2, 1, 50, 500, 5000, 1e9, 1e15}) {
            for (long node : new long[] {T.HOUR, 3 * T.DAY, 4000 * T.DAY, 1L << 60}) {
                for (double dv : new double[] {0.01, 5, 2400}) {
                    for (StateVector s : List.of(low, T.state(7e6, 0, 0, 0, 500, 0), T.state(7e6, 0, 0, 100, 5, 0),
                        T.state(1e4, 0, 0, 0, 2e5, 0), T.state(3, 0, 0, 0, 1e7, 0))) {
                        crafts.add(new Craft(T.EARTH, new Propulsion(5000, thrust, 3400), new FlightState(0, s, 15000)));
                        nodes.add(Plans.node(node, dv, 0, dv / 3));
                    }
                }
            }
        }
        for (int i = 0; i < crafts.size(); i++) {
            Craft c = crafts.get(i);
            ManoeuvreNode n = nodes.get(i);
            double s = least(() -> Plans.PLANNER.plan(c, List.of(n)), 30);
            worst.add(s, () -> Range.describe(c, List.of(n)));
            bad.require(s <= 30, () -> "R10: " + s + " s: " + Range.describe(c, List.of(n)));
        }
        // Chains past R4's limit on arrival sensitivity, where a search for a burn may go on longest.
        for (Draw.Case c : chains(T.count(100), Range.MOST_SENSITIVITY, 1e5)) {
            double limit = 30.0 * c.nodes().size();
            double s = least(() -> Plans.PLANNER.plan(c.craft(), c.nodes()), limit);
            worst.add(s / c.nodes().size(), c::toString);
            bad.require(s <= limit, () -> "R10: " + s + " s, limit " + limit + ": " + c);
        }
        T.report("cost-any-plan.txt", worst.toString());
        bad.check("cost of any plan");
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void windows() {
        List<String> lines = new ArrayList<>();
        T.Failures bad = new T.Failures();
        for (Meet.Request r : Meet.windows()) {
            Job job = () -> Meet.PLANNER.rendezvous(r.craft(), r.target(), r.q());
            for (int i = 0; i < 3; i++) {
                job.run();
            }
            double[] s = new double[5];
            Arrays.setAll(s, i -> seconds(job));
            Arrays.sort(s);
            lines.add(r.name() + ": median " + s[2] + " s of " + Arrays.toString(s));
            bad.require(s[2] <= 2, () -> "R10: " + r.name() + " takes " + s[2] + " s");
        }
        T.report("cost-windows.txt", String.join("\n", lines));
        bad.check("cost of W1 to W3");
    }

    private static Meet.Request large(String name, String body, StateVector craft, StateVector target, int parts,
                                      double low) {
        double mu = T.mu(body);
        double shorter = 1e6 * Math.min(Meet.period(craft, mu), Meet.period(target, mu));
        long span = (long) (33.99 * shorter);
        return Meet.request(name, new Craft(body, T.LARGE, new FlightState(0, craft, 1000)), target,
            new RendezvousRequest(0, span, parts, span, low, T.v(0, 0, 200)));
    }

    /** The largest requests of the search range: 34 by 34 periods. */
    @Test
    @Timeout(value = 60, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void largestInTheSearchRange() {
        double v = Math.sqrt(T.mu(T.EARTH) / 7e6);
        double s = Math.sqrt(T.mu(T.SUN) / 1.5e11);
        List<Meet.Request> all = List.of(
            large("low orbit, 1 part", T.EARTH, Meet.circle(6771000, 0), Meet.circle(6771000, 180), 1, 6471008.8),
            large("low orbit, 339 parts", T.EARTH, Meet.circle(6771000, 0), Meet.circle(6800000, 90), 339, 6471008.8),
            large("to a high orbit", T.EARTH, Meet.circle(6771000, 0), Meet.circle(42164000, 10), 30, 6471008.8),
            large("from a high orbit", T.EARTH, Meet.circle(42164000, 0), Meet.circle(6771000, 10), 30, 6471008.8),
            large("eccentric, inclined", T.EARTH, T.state(7e6, 0, 0, 0, v * 1.32, 0),
                T.state(0, 7.2e6, 0, -v * 1.2, 0, v * 0.4), 10, 0),
            large("heliocentric", T.SUN, T.state(1.5e11, 0, 0, 0, s, 0), T.state(0, 2.3e11, 0, -s * 0.8, 0, s * 0.02),
                100, 1e9));
        T.Failures bad = new T.Failures();
        List<String> lines = new ArrayList<>();
        for (Meet.Request r : all) {
            assertEquals(null, Meet.outside(r), "suite defect: " + r);
            DepartureWindows[] w = new DepartureWindows[1];
            double t = least(() -> w[0] = Meet.PLANNER.rendezvous(r.craft(), r.target(), r.q()), 120);
            lines.add(r.name() + ": " + t + " s");
            bad.require(t <= 120, () -> "R10: " + t + " s for " + r);
            Meet.check(r, w[0], bad, new T.Worst("arrival"));
            Meet.cheap(r, w[0], Meet.reference(r, w[0], Meet.FINENESS), bad, new Meet.Excess());
        }
        T.report("cost-largest.txt", String.join("\n", lines));
        bad.check("cost of the largest requests");
    }

    /** Any other request ends too, and items 1 to 5 hold. */
    @Test
    @Timeout(value = 300, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void anyRequestEnds() {
        T.Failures bad = new T.Failures();
        List<String> lines = new ArrayList<>();
        StateVector low = Meet.circle(6771000, 0);
        StateVector away = T.state(7e6, 0, 0, 0, 12000, 0);
        StateVector inside = T.state(2000, 0, 0, 0, Math.sqrt(T.mu(T.EARTH) / 2000), 0);
        long year = 365 * T.DAY;
        // Short burns: how long core takes to integrate years of thrust is not this node's.
        Trajectory burning = new PoweredTrajectory(T.CATALOG, T.EARTH, T.SMALL, new FlightState(0,
            Meet.circle(6791000, 9), 200), List.of(new Burn(500 * T.S, 1100 * T.S, 0.02, T.v(1, 0, 0),
                T.v(0, 0, 1e-3))), false);
        List<Trajectory> targets = List.of(coast(Meet.circle(6791000, 10)), coast(away), coast(inside), burning,
            new Bare(coast(Meet.circle(6791000, 10)), 0, 900 * T.S, Bare.End.FAILS));
        List<RendezvousRequest> requests = List.of(
            new RendezvousRequest(0, 10 * year, 1000, year, 6.4e6, Vector3.ZERO),
            new RendezvousRequest(0, 1L << 61, 1000, 1L << 61, 0, Vector3.ZERO),
            new RendezvousRequest(0, 1000, 1000, 1L << 61, 0, Vector3.ZERO),
            new RendezvousRequest(0, 1L << 61, 1, 1, 0, Vector3.ZERO));
        for (StateVector from : List.of(low, away, inside)) {
            Craft craft = new Craft(T.EARTH, T.SMALL, new FlightState(0, from, 200));
            for (int k = 0; k < targets.size(); k++) {
                for (RendezvousRequest q : requests) {
                    Meet.Request r = new Meet.Request("target " + k, craft, targets.get(k), low, q, 0);
                    DepartureWindows[] w = new DepartureWindows[1];
                    double t = least(() -> w[0] = Meet.PLANNER.rendezvous(craft, r.target(), q), 240);
                    lines.add(t + " s for " + r);
                    bad.require(t <= 240, () -> "R10: " + t + " s for " + r);
                    Meet.check(r, w[0], bad, new T.Worst("arrival"));
                }
            }
        }
        T.report("cost-any-request.txt", String.join("\n", lines));
        bad.check("requests outside the search range");
    }

    private static Trajectory coast(StateVector s) {
        return new KeplerCoast(T.CATALOG, T.astro(T.EARTH, 0, s), false);
    }
}
