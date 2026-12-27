package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.DoubleAccumulator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.TrajectoryResult;

/** Several burns: errors do not add up, however long the coasts between them (R3, R4). */
class BurnChainTest {
    private static final ManoeuvrePlanner PLANNER = new ManoeuvrePlanner(Fixtures.CATALOG);

    /**
     * Nodes on the intended path of a craft, each at most 40 periods after the one before, the
     * first large and the rest of any size.
     */
    private static void chain(Random random, boolean sun, int count, DoubleAccumulator worst,
            List<String> problems) {
        String body = sun ? BodyCatalog.SUN : BodyCatalog.EARTH;
        double mu = Fixtures.mu(body);
        double a = sun ? Fixtures.logUniform(random, 5e10, 5e12)
                : Fixtures.logUniform(random, 6.8e6, 1e9);
        StateVector state = Fixtures.orbit(mu, a, 0.3 * random.nextDouble(),
                180 * random.nextDouble(), 360 * random.nextDouble(),
                360 * random.nextDouble(), 360 * random.nextDouble());
        double ve = Fixtures.logUniform(random, 1_000, 60_000);
        double dry = 1_000;
        double propellant = 90_000;
        Propulsion engine = new Propulsion(dry, (dry + propellant) * (sun ? 2 : 3), ve);
        Craft craft = Fixtures.craft(body, engine, state, propellant);

        List<ManoeuvreNode> nodes = new ArrayList<>();
        List<StateVector> arcs = new ArrayList<>();
        List<Long> times = new ArrayList<>();
        StateVector from = state;
        long since = 0;
        double left = propellant;
        double previous = 0;
        for (int i = 0; i < count; i++) {
            double r = from.position().norm();
            double energy = from.velocity().dot(from.velocity()) / 2 - mu / r;
            // At most 40 periods of an ellipse, otherwise one period scale (R4). Ellipses of an
            // eccentricity above 0.75 are treated as the others: CR-2 in the ExecPlan.
            double h = from.position().cross(from.velocity()).norm();
            boolean round = energy < 0 && 1 - h * h / mu / (-mu / (2 * energy)) <= 0.75 * 0.75;
            double axis = round ? -mu / (2 * energy) : r;
            double period = 2 * Math.PI * Math.sqrt(axis / mu) * axis;
            double periods = i == 0 ? 0.3 : (round ? 40 : 1) * random.nextDouble();
            long time = since + (long) (period * 1e6 * periods)
                    + 100_000_000_000L / (sun ? 1 : 1000);
            // Nearly parabolic ellipses have periods beyond the clock limit of CORE-14.
            if (i > 0 && !round && time - since > period * 1e6 || time < since || time > 1L << 61) {
                break;
            }
            StateVector at = Fixtures.coast(body, since, from, time);
            double speed = at.velocity().norm();
            // Up to 1.6 ve, the largest of R4, or a good part of the orbital speed.
            double dv = i == 0 ? Math.min(1.6 * ve, (random.nextBoolean() ? 0.1 : 0.5) * speed)
                    : Fixtures.logUniform(random, 0.01,
                            random.nextBoolean() ? 1 : Math.min(1.6 * ve, 0.05 * speed));
            Vector3 change = Fixtures.direction(random).scale(dv);
            double needed = BurnFitter.propellantFor(engine, left, dv);
            double seconds = BurnFitter.fullThrottleTime(engine, needed);
            double distance = at.position().norm();
            // R4: at most 5 h and 0.5 rad.
            if (1.1 * needed > left || seconds > 18_000
                    || seconds * Math.sqrt(mu / distance) / distance > 0.5) {
                break;
            }
            // R4: both full-throttle times and 1 s after the node before.
            if (i > 0 && (time - since) / 1e6 < previous + seconds + 1) {
                break;
            }
            previous = seconds;
            left -= BurnFitter.propellantFor(engine, left, 1.03 * dv + 1e-4);
            ManoeuvreNode node = new ManoeuvreNode(time, NodeAxes.of(at).fromInertial(change));
            from = new StateVector(at.position(),
                    at.velocity().plus(node.inertial(at)));
            since = time;
            if (from.position().norm() < 0.2 * a) {
                break;
            }
            nodes.add(node);
            arcs.add(from);
            times.add(time);
        }
        String what = body + " " + craft + " " + nodes;
        PlanResult result = PLANNER.plan(craft, nodes);
        if (!(result instanceof PlanResult.Success success)) {
            problems.add(((PlanResult.Failure) result) + " " + what);
            return;
        }
        List<PlannedBurn> burns = success.plan().burns();
        assertEquals(nodes.size(), burns.size());
        for (int i = 0; i < burns.size(); i++) {
            long end = burns.get(i).burn().end();
            StateVector intended = Fixtures.coast(body, times.get(i), arcs.get(i), end);
            TrajectoryResult.Success flown =
                    (TrajectoryResult.Success) success.plan().trajectory().at(end);
            double position = flown.state().state().position().minus(intended.position()).norm()
                    / (0.1 + 4e-12 * intended.position().norm());
            double velocity = flown.state().state().velocity().minus(intended.velocity()).norm()
                    / (2e-5 + 4e-12 * intended.velocity().norm());
            worst.accumulate(Math.max(position, velocity));
            if (position > 1 || velocity > 1) {
                problems.add("burn " + i + " misses " + position + " " + velocity + " " + what);
            }
        }
    }

    private static void sweep(int cases, long seed) {
        DoubleAccumulator worst = new DoubleAccumulator(Math::max, 0);
        List<String> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
        IntStream.range(0, cases).parallel().forEach(i -> chain(new Random(seed * 1_000_003 + i),
                i % 2 == 0, i % 4 < 2 ? 2 : 5, worst, problems));
        System.out.printf("chains: %d plans, %d problems, worst %.3g of a limit%n", cases,
                problems.size(), worst.get());
        assertTrue(problems.isEmpty(), () -> problems.size() + " problems, first: "
                + problems.subList(0, Math.min(3, problems.size())));
    }

    @Test
    void errorsDoNotAddUpFromBurnToBurn() {
        sweep(600, 1);
    }

    @Test
    @Tag("slow")
    void errorsDoNotAddUpInALongSweep() {
        sweep(20_000, 2);
    }
}
