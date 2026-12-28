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
     * first large and the rest of any size. With {@code small}, about half of the rest are under
     * 0.001 m/s and some follow the one before within seconds.
     */
    private static void chain(Random random, boolean sun, int count, boolean small,
            DoubleAccumulator worst, List<String> problems) {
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
        HighPrecision path = HighPrecision.of(state);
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
            boolean tiny = small && i > 0 && random.nextBoolean();
            if (small && i > 0 && random.nextInt(4) == 0) {
                time = since + (long) (1e6 * (previous + Fixtures.logUniform(random, 1e-6, 100)
                        + (tiny ? 0 : 2)));
            }
            if (i > 0 && !ellipse && time - since > period * 1e6 || time <= since) {
                break;
            }
            HighPrecision there = path.after(mu, time - since);
            StateVector at = there.rounded();
            double speed = at.velocity().norm();
            // Up to 1.6 ve, the largest of R4, or a good part of the orbital speed.
            double dv = i == 0 ? Math.min(1.6 * ve, (random.nextBoolean() ? 0.1 : 0.5) * speed)
                    : tiny ? Fixtures.logUniform(random, 1e-9, 0.001)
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
            if (i > 0 && !tiny && (time - since) / 1e6 < previous + seconds + 1) {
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
        }
        check(craft, nodes, worst, problems);
    }

    /**
     * Plans, and checks R3 at the end of every burn against a path computed here, the propellant
     * and timing rules of R4, and that every node of at least 0.001 m/s has its burn.
     */
    private static void check(Craft craft, List<ManoeuvreNode> nodes, DoubleAccumulator worst,
            List<String> problems) {
        String body = craft.body();
        double mu = Fixtures.mu(body);
        Propulsion engine = craft.propulsion();
        String what = body + " " + craft + " " + nodes;
        PlanResult result = PLANNER.plan(craft, nodes);
        if (!(result instanceof PlanResult.Success success)) {
            problems.add(((PlanResult.Failure) result) + " " + what);
            return;
        }
        List<PlannedBurn> burns = success.plan().burns();
        // The intended path, in high precision: the planner's own rounding cannot hide in it.
        HighPrecision path = HighPrecision.of(craft.state().state());
        long since = craft.state().time();
        int i = 0;
        for (ManoeuvreNode node : nodes) {
            if (i >= burns.size() || !burns.get(i).node().equals(node)) {
                if (node.deltaV().norm() >= 0.001) {
                    problems.add("no burn for " + node + " " + what);
                }
                continue;
            }
            path = path.after(mu, node.time() - since).turned(node.deltaV());
            since = node.time();
            PlannedBurn burn = burns.get(i++);
            long end = burn.burn().end();
            HighPrecision intended = path.after(mu, end - since);
            double dv = node.deltaV().norm();
            double allowed = BurnFitter.propellantFor(engine,
                    burn.propellantLeft() + burn.propellantUsed(), 1.03 * dv + 1e-4);
            if (burn.propellantUsed() > allowed) {
                problems.add("burn " + (i - 1) + " uses " + burn.propellantUsed() / allowed + " "
                        + what);
            }
            if (burn.burn().start() - node.time() > 1000 || node.time() - end > 1000) {
                problems.add("burn " + (i - 1) + " is not at its node " + what);
            }
            TrajectoryResult.Success flown =
                    (TrajectoryResult.Success) success.plan().trajectory().at(end);
            StateVector about = intended.rounded();
            double position = intended.positionOff(flown.state().state().position()).norm()
                    / (0.1 + 4e-12 * about.position().norm());
            double velocity = intended.velocityOff(flown.state().state().velocity()).norm()
                    / (2e-5 + 4e-12 * about.velocity().norm());
            worst.accumulate(Math.max(position, velocity));
            if (position > 1 || velocity > 1) {
                problems.add("burn " + (i - 1) + " misses " + position + " " + velocity + " "
                        + what);
            }
        }
    }

    private static void sweep(int cases, long seed, boolean small) {
        DoubleAccumulator worst = new DoubleAccumulator(Math::max, 0);
        List<String> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
        IntStream.range(0, cases).parallel().forEach(i -> chain(new Random(seed * 1_000_003 + i),
                i % 2 == 0, i % 4 < 2 ? 2 : 5, small, worst, problems));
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
        sweep(600, 1, false);
    }

    @Test
    void tinyNodesBetweenOrdinaryOnes() {
        sweep(600, 3, true);
    }

    /**
     * A tiny burn did not correct the arrival at the next ordinary node, because the change it was
     * probed with was more than it had to give. It undid what the burn before had arranged, and
     * the last burn used 1.5 % more than R4 allows. Every node here keeps its burn.
     */
    @Test
    void aTinyBurnKeepsTheNextOrdinaryNodeOnTime() {
        Craft craft = Fixtures.craft(BodyCatalog.SUN,
                new Propulsion(1000, 182000, 53643.7898271423),
                new StateVector(new Vector3(5.123530201620382E11, 8.958552155703356E11,
                                -2.814977527774781E11),
                        new Vector3(5723.5002810777005, -3506.0766844811214,
                                -8525.008464824397)), 90000);
        List<ManoeuvreNode> nodes = List.of(
                new ManoeuvreNode(168097868009384L, new Vector3(-696.2738196162707,
                        619.0689991221735, -170.15682662427952)),
                new ManoeuvreNode(1522094046304519L, new Vector3(4.882303579810811E-7,
                        2.0492081522881396E-6, -2.9732517194421858E-6)),
                new ManoeuvreNode(18928174434116545L, new Vector3(0.049578799522611024,
                        -0.08338965541818473, 0.017437969377054278)),
                new ManoeuvreNode(29943523835792975L, new Vector3(1.7110481844511016E-9,
                        -6.4486288414244965E-9, 9.567486480109544E-9)),
                new ManoeuvreNode(45585455598437809L, new Vector3(-5.1779037809562,
                        -1.6536789370652623, -3.322698442362743)));
        keepsTheRules(craft, nodes);
        assertEquals(5, ((PlanResult.Success) PLANNER.plan(craft, nodes)).plan().burns().size());
    }

    /**
     * With a burn for each of three tiny nodes the last burn would use 3.2 % more than its change
     * needs, where R4 allows 3 %; they are left out instead (R2).
     */
    @Test
    void tinyNodesDoNotCostALaterBurnMorePropellantThanAllowed() {
        keepsTheRules(Fixtures.craft(BodyCatalog.SUN,
                new Propulsion(1000, 182000, 43157.01477049388),
                new StateVector(new Vector3(-1.2067005769509706E11, -7.525222744214722E10,
                                2.259831452004056E10),
                        new Vector3(-2903.4427080647997, 8816.48788455588, 32730.39294077375)),
                90000),
                List.of(new ManoeuvreNode(14027652933852L, new Vector3(6682.277894024491,
                                -5435.806925570404, -6612.543812543325)),
                        new ManoeuvreNode(3046939879998091L, new Vector3(-3.0514032237874706E-8,
                                8.846989837749707E-9, 1.4154978378294393E-8)),
                        new ManoeuvreNode(9720843376506616L, new Vector3(5.377585817509032E-9,
                                1.0619698646744055E-9, 6.528328809307301E-10)),
                        new ManoeuvreNode(12099265900147417L, new Vector3(1.6398945111487316E-9,
                                3.343906544534636E-9, -1.0078589199223764E-8)),
                        new ManoeuvreNode(18612832470271367L, new Vector3(-5.306902053504319,
                                6.10275171761201, -8.949312097292118))));
    }

    private static void keepsTheRules(Craft craft, List<ManoeuvreNode> nodes) {
        List<String> problems = new ArrayList<>();
        check(craft, nodes, new DoubleAccumulator(Math::max, 0), problems);
        assertTrue(problems.isEmpty(), problems::toString);
    }

    @Test
    @Tag("slow")
    void errorsDoNotAddUpInALongSweep() {
        sweep(20_000, 2, false);
        sweep(20_000, 4, true);
    }
}
