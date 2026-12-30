package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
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

/**
 * Plans succeed on very elongated paths up to R4's limit on arrival sensitivity: how far one step
 * of a {@code double} in the velocity after a node moves the arrival at the next.
 */
class ArrivalSensitivityTest {
    /** R4's limit, m. */
    private static final double LIMIT = 100;
    /** R4's limit on the coast between nodes is 40 periods. */
    private static final int MOST_PERIODS = 39;

    private record Case(Craft craft, List<ManoeuvreNode> nodes, double sensitivity) {}

    /** The largest arrival sensitivity of the nodes, as R4 defines it. */
    private static double sensitivity(Craft craft, List<ManoeuvreNode> nodes) {
        double mu = Fixtures.mu(craft.body());
        HighPrecision path = HighPrecision.of(craft.state().state(), nodes.size());
        long since = craft.state().time();
        HighPrecision ordinary = null;
        long ordinarySince = 0;
        double most = 0;
        for (ManoeuvreNode node : nodes) {
            path = path.after(mu, node.time() - since).turned(node.deltaV());
            since = node.time();
            if (node.deltaV().norm() >= 0.001) {
                if (ordinary != null) {
                    most = Math.max(most, ordinary.sensitivity(mu, since - ordinarySince));
                }
                ordinary = path;
                ordinarySince = since;
            }
        }
        return most;
    }

    /**
     * Two to eight nodes inside every range of R4 on a path of eccentricity within 0.05 of 1. The
     * number of periods between two ordinary nodes is often the most that keeps the sensitivity
     * under the limit. Most nodes are near periapsis, some anywhere, and some coasts have a tiny
     * node on the way. Null if fewer than two ordinary nodes were found.
     */
    private static Case elongated(Random random) {
        boolean sun = random.nextInt(3) > 0;
        String body = sun ? BodyCatalog.SUN : BodyCatalog.EARTH;
        double mu = Fixtures.mu(body);
        double low = sun ? Fixtures.logUniform(random, 1.5e8, 3e10)
                : Fixtures.logUniform(random, 6.6e6, 3e7);
        double a = Math.min(low / Fixtures.logUniform(random, 3e-4, 0.05), 5e12);
        StateVector state = Fixtures.orbit(mu, a, 1 - low / a, 180 * random.nextDouble(),
                360 * random.nextDouble(), 360 * random.nextDouble(),
                20 * random.nextDouble() - 10);
        double dry = Fixtures.logUniform(random, 10, 1e6);
        double propellant = dry * Fixtures.logUniform(random, 0.1, 90);
        double ve = Fixtures.logUniform(random, 500, 90_000);
        // The acceleration only grows, to at most that of the dry craft.
        double thrust = dry * Fixtures.logUniform(random, 0.2, 145);
        Propulsion engine = new Propulsion(dry, thrust, ve);
        Craft craft = Fixtures.craft(body, engine, state, propellant);

        List<ManoeuvreNode> nodes = new ArrayList<>();
        int count = 2 + random.nextInt(7);
        HighPrecision path = HighPrecision.of(state, 2 * count);
        long since = 0;
        double left = propellant;
        double previous = 0;
        int ordinary = 0;
        while (ordinary < count) {
            StateVector from = path.rounded();
            double period = period(mu, from);
            double passage = 2 * Math.PI * Math.sqrt(low / mu) * low;
            double lateness = random.nextInt(4) == 0 ? random.nextDouble() * period
                    : (random.nextDouble() - 0.5) * 0.2 * passage;
            int periods = 0;
            if (ordinary > 0) {
                // It grows about in proportion to the number of periods.
                double one = path.sensitivity(mu, (long) (1e6 * period));
                int fit = (int) Math.min(MOST_PERIODS, LIMIT / one);
                if (fit < 1) {
                    break;
                }
                periods = random.nextBoolean() ? fit : 1 + random.nextInt(fit);
            }
            double seconds = periods * period + lateness;
            if (ordinary == 0) {
                seconds = 1000 + Math.abs(lateness);
            }
            if (!(since + seconds * 1e6 < 4e18)) {
                break;
            }
            long time = since + (long) (seconds * 1e6);
            if (ordinary > 0 && path.sensitivity(mu, time - since) > LIMIT) {
                break;
            }
            long reached = since;
            HighPrecision there = path;
            if (ordinary > 0 && random.nextInt(4) == 0) {
                // Somewhere on the way, or just before the node.
                long tinyTime = random.nextBoolean() ? time - 20_000_000_000L
                        : since + (long) (random.nextDouble() * (time - since));
                if (tinyTime > since + (previous + 1) * 1e6 && tinyTime < time) {
                    ManoeuvreNode tiny = new ManoeuvreNode(tinyTime, Fixtures.direction(random)
                            .scale(Fixtures.logUniform(random, 1e-9, 0.00099)));
                    there = path.after(mu, tinyTime - since).turned(tiny.deltaV());
                    reached = tinyTime;
                    nodes.add(tiny);
                }
            }
            there = there.after(mu, time - reached);
            ManoeuvreNode node = ordinary(random, mu, engine, left, there.rounded(), time);
            double full = node == null ? 0 : BurnFitter.fullThrottleTime(engine,
                    BurnFitter.propellantFor(engine, left, node.deltaV().norm()));
            if (node == null || (time - reached) / 1e6 < previous + full + 2) {
                break;
            }
            HighPrecision after = there.turned(node.deltaV());
            nodes.add(node);
            left -= BurnFitter.propellantFor(engine, left, 1.03 * node.deltaV().norm() + 1e-4);
            previous = full;
            since = time;
            path = after;
            ordinary++;
            StateVector now = after.rounded();
            // Closed, in the supported range and clear of the centre, or it is the last.
            if (!(period(mu, now) > 0) || !(semiMajor(mu, now) < 7e12)
                    || !(periapsis(mu, now) > 0.3 * low)) {
                break;
            }
        }
        // A tiny node left at the end by a break is allowed, but proves nothing.
        return ordinary < 2 ? null : new Case(craft, nodes, sensitivity(craft, nodes));
    }

    /** A node inside R4's ranges at {@code at}, or null if none was drawn. */
    private static ManoeuvreNode ordinary(Random random, double mu, Propulsion engine,
            double propellant, StateVector at, long time) {
        double r = at.position().norm();
        double speed = at.velocity().norm();
        double circular = Math.sqrt(mu / r);
        double scale = 2 * Math.PI * Math.sqrt(r / mu) * r;
        if (speed < 0.22 * circular || speed > 2.4 * circular || scale < 900) {
            return null;
        }
        // Small enough, most of the time, that the path stays about as elongated.
        double small = Math.max(0.011, 0.1 * mu / (semiMajor(mu, at) * speed));
        for (int i = 0; i < 20; i++) {
            double dv = Fixtures.logUniform(random, 0.01,
                    Math.max(0.011, Math.min(small, engine.exhaustVelocity())));
            Vector3 change = Fixtures.direction(random).scale(dv);
            double needed = BurnFitter.propellantFor(engine, propellant, dv);
            double full = BurnFitter.fullThrottleTime(engine, needed);
            Vector3 after = at.velocity().plus(NodeAxes.of(at).toInertial(change));
            double thrust = engine.maxThrust() / (engine.dryMass() + propellant);
            if (1.12 * needed < propellant && full < 17_500 && thrust > 1.1e-3
                    && full * 2 * Math.PI / scale < 0.45
                    && after.norm() > 0.22 * circular && after.norm() < 2.4 * circular) {
                return new ManoeuvreNode(time, change);
            }
        }
        return null;
    }

    private static double semiMajor(double mu, StateVector s) {
        return 1 / (2 / s.position().norm() - s.velocity().dot(s.velocity()) / mu);
    }

    /** Not a positive number for a path that is not closed. */
    private static double period(double mu, StateVector s) {
        double a = semiMajor(mu, s);
        return 2 * Math.PI * Math.sqrt(a / mu) * a;
    }

    private static double periapsis(double mu, StateVector s) {
        Vector3 h = s.position().cross(s.velocity());
        double p = h.dot(h) / mu;
        return p / (1 + Math.sqrt(Math.max(0, 1 - p / semiMajor(mu, s))));
    }

    private static void sweep(int cases, long seed) {
        DoubleAccumulator worst = new DoubleAccumulator(Math::max, 0);
        List<String> problems = new CopyOnWriteArrayList<>();
        AtomicInteger plans = new AtomicInteger();
        AtomicInteger near = new AtomicInteger();
        IntStream.range(0, cases).parallel().forEach(i -> {
            Case drawn = elongated(new Random(seed * 1_000_003 + i));
            if (drawn == null) {
                return;
            }
            plans.incrementAndGet();
            if (drawn.sensitivity() > LIMIT / 4) {
                near.incrementAndGet();
            }
            List<String> found = new ArrayList<>();
            BurnChainTest.check(drawn.craft(), drawn.nodes(), worst, found);
            claimsAccuracy(drawn, found);
            for (String problem : found) {
                problems.add("case " + i + ", sensitivity " + drawn.sensitivity() + " m: "
                        + problem);
            }
        });
        System.out.printf("elongated chains: %d plans, %d of them above %.0f m, %d problems, "
                + "worst %.3g of a limit%n", plans.get(), near.get(), LIMIT / 4, problems.size(),
                worst.get());
        assertTrue(problems.isEmpty(), () -> problems.size() + " problems, first: "
                + problems.subList(0, Math.min(8, problems.size())));
        // The sweep is about the limit: it must reach it.
        assertTrue(near.get() > cases / 10, near + " near the limit");
    }

    /**
     * The flag of R4: true at the end of each burn unless the intended path up to there goes faster
     * than 99 km/s or farther than 9.9e11 m. The craft's extremes on each coast bound the path's,
     * and are taken well inside: about the Earth always, about the Sun for the higher paths.
     */
    private static void claimsAccuracy(Case drawn, List<String> problems) {
        if (!(new ManoeuvrePlanner(Fixtures.CATALOG).plan(drawn.craft(), drawn.nodes())
                instanceof PlanResult.Success s)) {
            return;
        }
        double mu = Fixtures.mu(drawn.craft().body());
        StateVector from = drawn.craft().state().state();
        for (PlannedBurn burn : s.plan().burns()) {
            double fastest = Math.sqrt(2 * mu / periapsis(mu, from));
            if (!(fastest < 97_000) || !(2 * semiMajor(mu, from) < 9.7e11)) {
                return;
            }
            if (!((TrajectoryResult.Success) s.plan().trajectory().at(burn.burn().end()))
                    .accuracyGuaranteed()) {
                problems.add("accuracy not claimed after " + burn.node());
            }
            from = burn.predicted().state();
            if (!(semiMajor(mu, from) > 0)) {
                return;
            }
        }
    }

    private static ManoeuvreNode node(long time, double x, double y, double z) {
        return new ManoeuvreNode(time, new Vector3(x, y, z));
    }

    private static void keepsTheRules(Craft craft, List<ManoeuvreNode> nodes) {
        double sensitivity = sensitivity(craft, nodes);
        assertTrue(sensitivity <= LIMIT, "not a case of R4: " + sensitivity + " m");
        List<String> problems = new ArrayList<>();
        BurnChainTest.check(craft, nodes, new DoubleAccumulator(Math::max, 0), problems);
        claimsAccuracy(new Case(craft, nodes, sensitivity), problems);
        assertTrue(problems.isEmpty(), problems::toString);
    }

    /**
     * No burn was found for the last node of either. The burn before it kept 5 cm of what it
     * inherited in position, within R3; so near the Sun the velocity that restores the period is
     * then more than R3 allows, and the craft came millions of metres off.
     */
    @Test
    void whatABurnKeepsInPositionDoesNotSpoilThePeriod() {
        keepsTheRules(Fixtures.craft(BodyCatalog.SUN,
                new Propulsion(42.10928758267098, 455.4938189130133, 22906.90925819227),
                new StateVector(new Vector3(-1.8177830427919164E8, -2.3521018469273996E7,
                                1.4270997815355804E7),
                        new Vector3(-237836.27153635005, 436772.5079961834, -1093583.6137324094)),
                3407.924846728679),
                List.of(node(1082519130L, 0.028431313668512856, 0.03361032187962884,
                                0.030396620435333643),
                        node(603049544354505L, 0.13099346303003434, -0.4792611849197757,
                                0.27104687359543406),
                        node(1206411583707942L, 0.01795805503437215, 0.011727664312463873,
                                0.017474162650225854),
                        node(1723617001647819L, 19.134244552209907, -5.518779335827261,
                                5.883650078360075)));
        keepsTheRules(Fixtures.craft(BodyCatalog.SUN,
                new Propulsion(11973.44513599279, 1348328.8645480664, 6304.054072556382),
                new StateVector(new Vector3(6.848998566819234E7, 1.2498520820887E8,
                                -1.4838011081834444E8),
                        new Vector3(955184.5049313701, -612789.3680645002, 44752.53672887596)),
                1543.0967284078624),
                List.of(node(1157383151L, -0.18046589096708965, -0.023122901434399795,
                                -0.11411959469151907),
                        node(275145302670768L, -0.3284544149240544, 0.3059885546521422,
                                -0.20299176457749957),
                        node(549550034181822L, 0.2283207140344394, 0.5987848646874482,
                                -0.612194325000451),
                        node(824492954632420L, -15.28589285234317, -16.67058933487502,
                                -17.824324485406397)));
    }

    /**
     * The same about the Earth, across the path: 8 cm kept at a low periapsis turned the orbit by
     * enough to be 245 m off at the fifth node, which is far out.
     */
    @Test
    void whatABurnKeepsInPositionDoesNotTurnTheOrbit() {
        keepsTheRules(Fixtures.craft(BodyCatalog.EARTH,
                new Propulsion(28.992406420887654, 62.25229400213916, 1177.4079079036032),
                new StateVector(new Vector3(2703779.09420053, 1.619825093328347E7,
                                -6192298.981386966),
                        new Vector3(535.0310325577129, -2726.8270900736798, -6139.079784246139)),
                583.8840357749824),
                List.of(node(2978626628L, -0.02944305838115237, 0.008642066934585945,
                                0.14625443876509056),
                        node(13137124214558964L, -0.00515939788619493, -0.00554671908023753,
                                -0.01113463941295757),
                        node(28038952660024976L, 0.02686868143212266, 0.017607421138574986,
                                -0.031205658531394148),
                        node(39706385242072222L, 0.013058552745765145, -0.02287990469187168,
                                -0.022321472589367508),
                        node(50116840547982184L, 0.007578853749760737, 0.005677177044407947,
                                0.011020952244343466)));
    }

    /**
     * The burn of the tiny second node is spread over as long as may be. It was made 4 s longer
     * than the 6 h for which CORE-06 guarantees accuracy, and no later burn could claim it.
     */
    @Test
    void aBurnSpreadOverHoursKeepsTheAccuracyFlag() {
        keepsTheRules(Fixtures.craft(BodyCatalog.EARTH,
                new Propulsion(24871.125855948987, 12399.962296677682, 3445.340979575942),
                new StateVector(new Vector3(5705849.720611533, -3238051.790882346,
                                -2183744.874693472),
                        new Vector3(-2689.548476899762, -9218.59144859811, 4801.60308330557)),
                86048.34587090038),
                List.of(node(1270611971L, -0.02249999186678916, 0.0070660674402956555,
                                -0.016104803780643943),
                        node(11645121183362705L, -7.238517775363292E-6, -1.0355870178215419E-4,
                                -5.015672124761921E-5),
                        node(11645141183362705L, 0.08305991671189254, -0.0035315275709679613,
                                0.040519784156689435),
                        node(25137812450734719L, 0.00863363767283859, -0.016789332784804774,
                                -0.0036049638035523415)));
    }

    /**
     * Ten thousand years, 7,100 km of sensitivity, with a tiny node just before the last: R4 does
     * not count the coast from the tiny one, so either a plan within R3 or a failure is right.
     */
    @Test
    void farBeyondTheLimitAPlanIsAccurateOrRefused() {
        Craft craft = new Craft(BodyCatalog.SUN, new Propulsion(5000, 200000, 30000),
                new FlightState(0, new StateVector(
                        new Vector3(-2.940032644239154E8, 8.824683328497083E8,
                                3.6716715815280765E8),
                        new Vector3(-475118.41091942147, -186936.48896717626,
                                68849.2078011729)), 15000));
        long last = 315576084196682368L;
        List<ManoeuvreNode> nodes = List.of(node(1000000000L, 0, 0.5, 0.3),
                node(last - 10_000_000, 1e-4, 0, 0), node(last, 0.01, 0, 0));
        assertTrue(sensitivity(craft, nodes) > 1e6);
        if (new ManoeuvrePlanner(Fixtures.CATALOG).plan(craft, nodes)
                instanceof PlanResult.Success) {
            List<String> problems = new ArrayList<>();
            BurnChainTest.check(craft, nodes, new DoubleAccumulator(Math::max, 0), problems);
            assertTrue(problems.stream().noneMatch(p -> p.contains(" misses ")),
                    problems::toString);
        }
    }

    @Test
    void elongatedChainsSucceedUpToTheLimit() {
        sweep(250, 1);
    }

    @Test
    @Tag("slow")
    void manyElongatedChainsSucceedUpToTheLimit() {
        sweep(10_000, 2);
    }
}
