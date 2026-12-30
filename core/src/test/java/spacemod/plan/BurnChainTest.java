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
     * 0.001 m/s and some follow the one before within seconds. With {@code elongated} the
     * eccentricity is within 0.04 of 1 and the periapsis low, about the Sun faster than 99 km/s
     * there, and the nodes are near periapsis, a few whole periods apart. Coasts over 100 years
     * are left out: beyond a few hundred, one step of a {@code double} in the state after a burn
     * moves the arrival at the next node by kilometres, and plans fail (ExecPlan, CR-4).
     */
    private static void chain(Random random, boolean sun, int count, boolean small,
            boolean elongated, DoubleAccumulator worst, List<String> problems) {
        String body = sun ? BodyCatalog.SUN : BodyCatalog.EARTH;
        double mu = Fixtures.mu(body);
        double a = sun ? Fixtures.logUniform(random, 5e10, 5e12)
                : Fixtures.logUniform(random, 6.8e6, 1e9);
        double e = 0.3 * random.nextDouble();
        double low = a;
        if (elongated) {
            e = 1 - Fixtures.logUniform(random, 3e-3, 0.04);
            low = sun ? Fixtures.logUniform(random, 1.5e8, 3e9)
                    : Fixtures.logUniform(random, 7e6, 3e7);
            a = low / (1 - e);
        }
        StateVector state = Fixtures.orbit(mu, a, e, 180 * random.nextDouble(),
                360 * random.nextDouble(), 360 * random.nextDouble(),
                elongated ? 0 : 360 * random.nextDouble());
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
            if (elongated) {
                periods = Math.ceil(5 * random.nextDouble());
            }
            long time = since + (long) (period * 1e6 * periods)
                    + (elongated ? 0 : 100_000_000_000L / (sun ? 1 : 1000));
            boolean tiny = small && i > 0 && random.nextBoolean();
            if (small && i > 0 && random.nextInt(4) == 0) {
                time = since + (long) (1e6 * (previous + Fixtures.logUniform(random, 1e-6, 100)
                        + (tiny ? 0 : 2)));
            }
            if (i > 0 && !ellipse && time - since > period * 1e6 || time <= since
                    || elongated && time - since > 3_156_000_000_000_000L) {
                break;
            }
            HighPrecision there = path.after(mu, time - since);
            StateVector at = there.rounded();
            double speed = at.velocity().norm();
            // R4: the speed is 0.2 to 2.5 times that of a circle there.
            double circular = Math.sqrt(mu / at.position().norm());
            if (elongated && !(speed >= 0.25 * circular && speed <= 2 * circular)) {
                break;
            }
            // Up to 1.6 ve, the largest of R4, or a good part of the orbital speed.
            double dv = i == 0 ? Math.min(1.6 * ve, (random.nextBoolean() ? 0.1 : 0.5) * speed)
                    : tiny ? Fixtures.logUniform(random, 1e-9, 0.001)
                    : Fixtures.logUniform(random, 0.01,
                            random.nextBoolean() ? 1 : Math.min(1.6 * ve, 0.05 * speed));
            if (elongated && i == 0) {
                // Small enough that the orbit after it is still about as elongated.
                dv = Math.min(dv, 0.01 * speed);
            }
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
            if (from.position().norm() < 0.2 * low) {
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
    static void check(Craft craft, List<ManoeuvreNode> nodes, DoubleAccumulator worst,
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
        HighPrecision path = HighPrecision.of(craft.state().state(), nodes.size());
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
        sweep(cases, seed, small, false);
    }

    private static void sweep(int cases, long seed, boolean small, boolean elongated) {
        DoubleAccumulator worst = new DoubleAccumulator(Math::max, 0);
        List<String> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
        IntStream.range(0, cases).parallel().forEach(i -> chain(new Random(seed * 1_000_003 + i),
                i % 2 == 0, i % 4 < 2 ? 2 : 5, small, elongated, worst, problems));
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

    @Test
    void fastAndElongatedChainsKeepTheRules() {
        sweep(600, 5, false, true);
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

    /**
     * The case of verification report R003, F6: a correction of 0.54 m/s, 34 ms long, on an orbit
     * of eccentricity 0.996 about the Sun. The first burn leaves the craft 5 mm off, well within
     * R3. The second turned at 39 rad/s to remove that, and used 4.8 % more propellant than R4
     * allows: the burn without the turn was passed over because neither could have the accuracy
     * flag, the path before it being faster than CORE-06 guarantees.
     */
    @Test
    void aShortBurnDoesNotTurnForWhatIsAlreadyWithinTheLimits() {
        Craft craft = correctingCraft(1);
        List<ManoeuvreNode> nodes = correctingNodes(1, 1647077007520L,
                new Vector3(0.49685528597592843, -0.15251314894971257, -0.14902720318255083));
        keepsTheRules(craft, nodes);
        PlannedBurn burn = ((PlanResult.Success) PLANNER.plan(craft, nodes)).plan().burns().get(1);
        // Turning by 0.1 rad over a burn costs 0.04 % of its propellant.
        double angle = burn.burn().angularVelocity().norm()
                * (burn.burn().end() - burn.burn().start()) / 1e6;
        assertTrue(angle < 0.1, "turns by " + angle + " rad");
    }

    /** F6 with its numbers moved a little and the correction of other sizes and times. */
    @Test
    void shortCorrectionsNearTheCaseOfF6KeepTheRules() {
        List<String> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
        IntStream.range(0, 600).parallel().forEach(i -> {
            Random random = new Random(i);
            double spread = Fixtures.logUniform(random, 1e-9, 0.1);
            double factor = 1 + spread * (2 * random.nextDouble() - 1);
            long time = 388381062334L + (long) (1258695945186L * (0.2 + 2 * random.nextDouble()));
            Vector3 change = Fixtures.direction(random)
                    .scale(Fixtures.logUniform(random, 0.05, 20));
            check(correctingCraft(factor), correctingNodes(factor, time, change),
                    new DoubleAccumulator(Math::max, 0), problems);
        });
        assertTrue(problems.isEmpty(), () -> problems.size() + " problems, first: "
                + problems.subList(0, Math.min(3, problems.size())));
    }

    private static Craft correctingCraft(double factor) {
        return new Craft(BodyCatalog.SUN,
                new Propulsion(4090.633019720659, 169074.51858189693 * factor, 85588.5167911836),
                new FlightState(212840551958L, new StateVector(
                        new Vector3(6.936713744417192E9, 3.4154794964908606E8,
                                5.588195085924497E9),
                        new Vector3(57836.998585869995, -123305.64030452991, -46906.6747499076)
                                .scale(factor)),
                        26352.646123400144));
    }

    private static List<ManoeuvreNode> correctingNodes(double factor, long time, Vector3 change) {
        return List.of(
                new ManoeuvreNode(388381062334L, new Vector3(-94300.06940810976,
                        2303.090369097562, -18581.149833665982).scale(factor)),
                new ManoeuvreNode(time, change));
    }

    private static Craft solarCraft(long time, double[] r, double[] v) {
        return new Craft(BodyCatalog.SUN, new Propulsion(5000, 200000, 30000),
                new FlightState(time, new StateVector(new Vector3(r[0], r[1], r[2]),
                        new Vector3(v[0], v[1], v[2])), 15000));
    }

    private static ManoeuvreNode node(long time, double x, double y, double z) {
        return new ManoeuvreNode(time, new Vector3(x, y, z));
    }

    /**
     * Verification report R004, F7: seven nodes over 168 years on a very elongated path, each
     * coast multiplying an error of the intended path by thousands. Followed to 31 digits it was
     * off, and the plan was a Success 2.3 times outside R3.
     */
    @Test
    void theIntendedPathIsFollowedToAsManyDigitsAsItNeeds() {
        keepsTheRules(solarCraft(1000000000L,
                new double[] {4.2508423705041444E8, 2.5116000311263987E8, -5.749381878944501E8},
                new double[] {245800.93128561307, 401541.21152176935, 357146.5552314012}),
                List.of(node(50570963452498L, -0.5567893290311972, 6.2084237113089436E-12,
                                -1.0484299563810757E-11),
                        node(833726937412328L, -2.350531485776017, -0.4016862209755707,
                                0.6908115762079895),
                        node(1588701230784623L, 3.8857082311765705, 1.3595134916243206E-12,
                                9.971662485473712E-13),
                        node(2423634497589599L, 1.5052561389297132, 0.4971708302789267,
                                -0.04840998174143896),
                        node(3386730142019871L, 12.65638297948297, 4.652159000365346E-12,
                                -8.041050491381364E-12),
                        node(4288782764115444L, -1.6627299330294716, 9.373404570640836E-12,
                                7.288661370809264E-12),
                        node(5292291093292542L, -0.03792345416179464, -0.012033414418245443,
                                0.028644268742362214)));
    }

    /**
     * R004, F8 and F9: the first burn did not leave the craft on time for the second, which lasts
     * milliseconds and cannot move it. The burns tried for that were nudged by about one step of
     * a {@code double}, so thousands of tries gave a few dozen different states.
     */
    @Test
    void theFirstBurnLeavesTheCraftOnTimeAfterDecades() {
        keepsTheRules(solarCraft(1000000000L,
                new double[] {-8.071251851559409E8, 3.7283581992866987E8, 5.513620156445289E8},
                new double[] {-248100.83507155257, -432466.8704178836, -70750.77918567178}),
                List.of(node(6637281456L, 15.518956220357579, -1.10031218942389E-11,
                                -6.316384298320969E-13),
                        node(1363233961337000L, -0.010184776669583907, 0.0032971478868988637,
                                -0.0029729336384865667)));
        keepsTheRules(solarCraft(1000000000L,
                new double[] {-9.37838236600112E8, 9.678707807930154E7, 1.711803953984397E8},
                new double[] {-92564.07108787641, -453116.5224291285, -250930.02540525325}),
                List.of(node(2866656785L, 0.8405014440764035, -0.06905688559085656,
                                -0.3359610288370077),
                        node(2876018320106093L, 0.0022938857001079636, 0.05960146065775995,
                                -0.007076220997881384)));
    }

    /**
     * One coast of one period, of 20 to 100 years, with a periapsis down to the lowest R4 allows
     * about the Sun, then 0.01 m/s: the hardest shape for being on time.
     */
    @Test
    void aShortCorrectionAfterADecadesLongOrbitSucceeds() {
        double mu = Fixtures.mu(BodyCatalog.SUN);
        List<String> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
        IntStream.range(0, 100).parallel().forEach(i -> {
            Random random = new Random(i);
            double period = Fixtures.logUniform(random, 20, 100) * 3.15576e7;
            double low = Fixtures.logUniform(random, 3.8e8, 2e9);
            double a = Math.cbrt(mu * Math.pow(period / (2 * Math.PI), 2));
            StateVector state = Fixtures.orbit(mu, a, 1 - low / a, 180 * random.nextDouble(),
                    360 * random.nextDouble(), 360 * random.nextDouble(), 0);
            ManoeuvreNode first = new ManoeuvreNode(1_000_000_000L,
                    Fixtures.direction(random).scale(0.2));
            StateVector after = HighPrecision.of(state).after(mu, first.time())
                    .turned(first.deltaV()).rounded();
            double axis = 1 / (2 / after.position().norm()
                    - after.velocity().dot(after.velocity()) / mu);
            ManoeuvreNode second = new ManoeuvreNode(
                    (long) (2e6 * Math.PI * Math.sqrt(axis / mu) * axis),
                    Fixtures.direction(random).scale(0.01));
            check(solarCraft(0, new double[] {state.position().x(), state.position().y(),
                    state.position().z()}, new double[] {state.velocity().x(),
                        state.velocity().y(), state.velocity().z()}),
                    List.of(first, second), new DoubleAccumulator(Math::max, 0), problems);
        });
        assertTrue(problems.isEmpty(), () -> problems.size() + " problems, first: "
                + problems.subList(0, Math.min(3, problems.size())));
    }

    /**
     * Coasts of 3 to 9 years that had no burn found. The change that aiming asked for was too fine
     * for the state to show, and the burns tried after it were nudged only across the direction
     * that moves the arrival, so the craft stayed metres off.
     */
    @Test
    void whatAimingCannotTakeAwayTheNudgesDo() {
        for (int i : new int[] {2706, 3385, 10968}) {
            aCorrectionAfterOneElongatedOrbit(i);
        }
    }

    /** One orbit about the Sun of periapsis near the lowest R4 allows, then 0.01 m/s. */
    private static void aCorrectionAfterOneElongatedOrbit(int i) {
        double mu = Fixtures.mu(BodyCatalog.SUN);
        Random random = new Random(i);
        int orbits = random.nextInt(3) == 0 ? 2 + random.nextInt(39) : 1;
        double period = Fixtures.logUniform(random, 1, 1000) * 3.15576e7 / orbits;
        double low = Fixtures.logUniform(random, 3.8e8, 3e9);
        double a = Math.cbrt(mu * Math.pow(period / (2 * Math.PI), 2));
        StateVector state = Fixtures.orbit(mu, a, 1 - low / a, 180 * random.nextDouble(),
                360 * random.nextDouble(), 360 * random.nextDouble(), 0);
        double seconds = Fixtures.logUniform(random, 0.01, 300);
        Craft craft = new Craft(BodyCatalog.SUN, new Propulsion(5000, 20000 / seconds, 30000),
                new FlightState(0, state, 15000));
        ManoeuvreNode first = new ManoeuvreNode(1_000_000_000L,
                Fixtures.direction(random).scale(1));
        StateVector after = HighPrecision.of(state).after(mu, first.time())
                .turned(first.deltaV()).rounded();
        double axis = 1 / (2 / after.position().norm()
                - after.velocity().dot(after.velocity()) / mu);
        long next = (long) (2e6 * Math.PI * Math.sqrt(axis / mu) * axis) * orbits;
        keepsTheRules(craft, List.of(first,
                new ManoeuvreNode(next, Fixtures.direction(random).scale(0.01))));
    }

    /** Two plans that C4 recorded as open defects: after 53 years, and over 300 years. */
    @Test
    void theOpenDefectsOfC4AreGone() {
        keepsTheRules(new Craft(BodyCatalog.SUN,
                new Propulsion(1000.0, 182000.0, 2050.6973765371117),
                new FlightState(0, new StateVector(
                        new Vector3(2.413566967771453E8, 9.633518015524912E8, -8613981.600566525),
                        new Vector3(-290038.38014761155, 68917.63410060923,
                                -419176.4701734101)), 90000)),
                List.of(node(6040255845661L, 2487.832388348601, -1101.2053419674335,
                                1834.0549913933155),
                        node(827731919039990L, -0.05435856767724828, 0.04014573822521916,
                                0.02257486937888571),
                        node(1648738221239365L, -0.0173263184483182, 0.7656140626242469,
                                -0.1405956598551553),
                        node(2469526278214933L, 0.916657218166047, -0.3400144841891841,
                                0.12840208593495844),
                        node(4134464421594328L, 0.027287747020033493, 0.03293363144917365,
                                -0.0706886375261485)));
        keepsTheRules(new Craft(BodyCatalog.EARTH,
                new Propulsion(1000.0, 273000.0, 14034.702598285765),
                new FlightState(0, new StateVector(
                        new Vector3(-4219620.346868936, -1.0378330363830626E7,
                                6124350.814938041),
                        new Vector3(-5948.715905287574, -609.2917181271064,
                                -5131.115829242598)), 90000)),
                List.of(node(100000000L, 18.21355011613357, -29.7958563255969,
                                -70.59215493711903),
                        node(2005391473248403L, 0.4638478694639815, 0.3066144743477557,
                                -0.7944792524548547),
                        node(8940539501379585L, -23.38685954735689, 262.81741061796777,
                                -86.41167042174574),
                        node(9280068227407775L, 3.0152777414532577, 1.4879103912218545,
                                2.5478954078234572),
                        node(9736142831265608L, 0.33483255457058536, -0.12335427461783238,
                                -0.0011379409813082391)));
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
        sweep(20_000, 6, false, true);
    }
}
