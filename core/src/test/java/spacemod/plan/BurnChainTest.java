package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.DoubleAccumulator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.FlightState;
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
        // The intended path, in high precision: the planner's own rounding cannot hide in it.
        List<HighPrecision> arcs = new ArrayList<>();
        HighPrecision path = HighPrecision.of(state);
        List<Long> times = new ArrayList<>();
        StateVector from = state;
        long since = 0;
        double left = propellant;
        double previous = 0;
        for (int i = 0; i < count; i++) {
            double r = from.position().norm();
            double energy = from.velocity().dot(from.velocity()) / 2 - mu / r;
            // At most 40 periods of an ellipse, otherwise one period scale (R4).
            boolean ellipse = energy < 0;
            double axis = ellipse ? -mu / (2 * energy) : r;
            double period = 2 * Math.PI * Math.sqrt(axis / mu) * axis;
            double periods = i == 0 ? 0.3 : (ellipse ? 40 : 1) * random.nextDouble();
            long time = since + (long) (period * 1e6 * periods)
                    + 100_000_000_000L / (sun ? 1 : 1000);
            if (i > 0 && !ellipse && time - since > period * 1e6 || time < since) {
                break;
            }
            HighPrecision there = path.after(mu, time - since);
            StateVector at = there.rounded();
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
            path = there.turned(node.deltaV());
            from = path.rounded();
            since = time;
            if (from.position().norm() < 0.2 * a) {
                break;
            }
            nodes.add(node);
            arcs.add(path);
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
            HighPrecision intended = arcs.get(i).after(mu, end - times.get(i));
            TrajectoryResult.Success flown =
                    (TrajectoryResult.Success) success.plan().trajectory().at(end);
            StateVector about = intended.rounded();
            double position = intended.positionOff(flown.state().state().position()).norm()
                    / (0.1 + 4e-12 * about.position().norm());
            double velocity = intended.velocityOff(flown.state().state().velocity()).norm()
                    / (2e-5 + 4e-12 * about.velocity().norm());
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

    /**
     * The plan of verification report R001, F1: five nodes over 1.8 years about the Earth, whose
     * fifth burn ended 0.22 m from the path, the limit being 0.1 m, because the planner rounded
     * the path it aimed at.
     */
    @Test
    void theIntendedPathDoesNotDriftAlongAChain() {
        Propulsion engine = new Propulsion(147273.39286632885, 576296.2327276566,
                9218.296901056628);
        StateVector state = new StateVector(
                new Vector3(1.2274059755660469E7, -9414700.263815248, -1.0127766474629402E7),
                new Vector3(1660.8768409455665, -4066.2916079983293, 2375.3499850795074));
        Craft craft = new Craft(BodyCatalog.EARTH, engine,
                new FlightState(853832085568L, state, 311170.1747090501));
        List<ManoeuvreNode> nodes = List.of(
                new ManoeuvreNode(1199137779782L, new Vector3(745.0556012510401,
                        -685.1566209707819, 574.1961976721791)),
                new ManoeuvreNode(4159325676910L, new Vector3(0.004811548582350722,
                        -0.02150853839080445, 0.0011954947489905832)),
                new ManoeuvreNode(6611065758277L, new Vector3(-3865.714418202864,
                        2866.400259067529, 4143.67327034674)),
                new ManoeuvreNode(30695631487287L, new Vector3(-0.006523987125575782,
                        -0.0026024066165386485, -0.008389956079677425)),
                new ManoeuvreNode(59005858298925L, new Vector3(-917.4335971501145,
                        -60.9583184382767, 201.78969647664016)));
        PlanResult.Success result =
                assertInstanceOf(PlanResult.Success.class, PLANNER.plan(craft, nodes));

        double mu = Fixtures.mu(BodyCatalog.EARTH);
        HighPrecision path = HighPrecision.of(state);
        long since = craft.state().time();
        List<PlannedBurn> burns = result.plan().burns();
        for (int i = 0; i < nodes.size(); i++) {
            long time = nodes.get(i).time();
            path = path.after(mu, time - since).turned(nodes.get(i).deltaV());
            since = time;
            long end = burns.get(i).burn().end();
            HighPrecision intended = path.after(mu, end - time);
            TrajectoryResult.Success flown =
                    (TrajectoryResult.Success) result.plan().trajectory().at(end);
            double r = intended.rounded().position().norm();
            double v = intended.rounded().velocity().norm();
            assertTrue(intended.positionOff(flown.state().state().position()).norm()
                    <= 0.1 + 4e-12 * r, "position at the end of burn " + i);
            assertTrue(intended.velocityOff(flown.state().state().velocity()).norm()
                    <= 2e-5 + 4e-12 * v, "velocity at the end of burn " + i);
            assertTrue(intended.positionOff(burns.get(i).intended().state().position()).norm()
                    <= 1e-3, "intended state of burn " + i);
        }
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
