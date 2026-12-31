package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.TrajectoryResult;

/** R2, R5 and R11 for plans. */
class ManoeuvrePlannerTest {
    private static final ManoeuvrePlanner PLANNER = new ManoeuvrePlanner(Fixtures.CATALOG);
    private static final long SECOND = 1_000_000;
    private static final StateVector LEO =
            Fixtures.orbit(Fixtures.EARTH, 6.771e6, 0, 51.6, 0, 0, 0);
    private static final Craft CRAFT =
            Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL, LEO, 200);

    private static ManoeuvreNode node(long seconds, double prograde) {
        return new ManoeuvreNode(seconds * SECOND, new Vector3(prograde, 0, 0));
    }

    private static ManoeuvrePlan success(Craft craft, ManoeuvreNode... nodes) {
        PlanResult result = PLANNER.plan(craft, List.of(nodes));
        ManoeuvrePlan plan = assertInstanceOf(PlanResult.Success.class, result,
                result::toString).plan();
        assertEquals(craft.body(), result.body());
        assertEquals(craft.body(), plan.body());
        return plan;
    }

    private static PlanResult.Failure failure(Craft craft, ManoeuvreNode... nodes) {
        PlanResult result = PLANNER.plan(craft, List.of(nodes));
        PlanResult.Failure failure = assertInstanceOf(PlanResult.Failure.class, result,
                result::toString);
        assertEquals(craft.body(), failure.body());
        return failure;
    }

    @Test
    void aPlanHasOneBurnForEachNodeAndItsTrajectoryIsFlownFromTheCraftsState() {
        ManoeuvreNode first = node(600, 50);
        ManoeuvreNode second = new ManoeuvreNode(3000 * SECOND, new Vector3(-20, 30, 10));
        ManoeuvrePlan plan = success(CRAFT, first, second);
        assertEquals(List.of(first, second),
                plan.burns().stream().map(PlannedBurn::node).toList());
        List<Burn> burns = plan.burns().stream().map(PlannedBurn::burn).toList();
        PoweredTrajectory flown = new PoweredTrajectory(Fixtures.CATALOG, BodyCatalog.EARTH,
                Fixtures.SMALL, CRAFT.state(), burns, false);
        double propellant = CRAFT.state().propellant();
        for (PlannedBurn b : plan.burns()) {
            TrajectoryResult.Success end = (TrajectoryResult.Success) flown.at(b.burn().end());
            assertEquals(end.state(), b.predicted());
            assertEquals(plan.trajectory().at(b.burn().end()), end);
            assertEquals(end.propellant().orElseThrow(), b.propellantLeft());
            assertEquals(propellant - b.propellantLeft(), b.propellantUsed());
            propellant = b.propellantLeft();
            assertEquals(b.burn().end(), b.intended().t());
            assertTrue(b.burn().start() < b.node().time() && b.node().time() < b.burn().end());
        }
        assertTrue(burns.get(0).end() <= burns.get(1).start());
        // The first intended state is on the coast after the first node, applied at once.
        HighPrecision intended = HighPrecision.of(LEO)
                .after(Fixtures.EARTH, first.time())
                .turned(first.deltaV())
                .after(Fixtures.EARTH, burns.get(0).end() - first.time());
        AstroState reported = plan.burns().get(0).intended();
        assertEquals(BodyCatalog.EARTH, reported.body());
        assertEquals(burns.get(0).end(), reported.t());
        assertEquals(intended.rounded(), reported.state());
    }

    @Test
    void nodesFrom1e9MetresASecondGetABurn() {
        assertTrue(success(CRAFT).burns().isEmpty());
        assertTrue(success(CRAFT, node(600, 0.999e-9), node(700, 0)).burns().isEmpty());
        for (double size : new double[] {1e-9, 1e-6, 0.000999, 0.001}) {
            assertEquals(1, success(CRAFT, node(600, size), node(700, 0)).burns().size());
        }
        assertEquals(2, success(CRAFT, node(600, 100), node(3000, 0.0005)).burns().size());
    }

    @Test
    void whereThereIsNoBurnForATinyNodeItIsAbsent() {
        // No burn fits a second before a large one: it does not turn the axes or take up time.
        ManoeuvreNode big = node(601, 100);
        assertEquals(success(CRAFT, big).burns(),
                success(CRAFT, node(600, 0.0009), big).burns());
        // Nor inside one.
        assertEquals(success(CRAFT, node(600, 300)).burns(),
                success(CRAFT, node(600, 300), node(603, 0.0005)).burns());
    }

    @Test
    void aFailureIsThatOfThePlanWithoutTheTinyNodes() {
        // With the tiny node the first failure would be its own, for want of time.
        PlanResult.Failure failure =
                failure(CRAFT, node(600, 400), node(601, 0.0005), node(3000, 400));
        assertEquals(PlanFailure.INSUFFICIENT_PROPELLANT, failure.reason());
        assertEquals(2, failure.node());
    }

    /**
     * Verification report R002, F5: on a path that leaves the body, a node more than about 300
     * times as far out as the start of its coast was said to have no state.
     */
    @Test
    void aNodeFarAlongAnEscapePathHasAState() {
        double day = 86_400;
        Craft escaping = Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL,
                new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 11_320, 0)), 200);
        for (double days : new double[] {7, 10, 30, 1000}) {
            ManoeuvreNode correction = node((long) (days * day), 1);
            PlannedBurn burn = success(escaping, correction).burns().get(0);
            StateVector before = Fixtures.coast(BodyCatalog.EARTH, 0, escaping.state().state(),
                    correction.time());
            StateVector intended = Fixtures.coast(BodyCatalog.EARTH, correction.time(),
                    new StateVector(before.position(),
                            before.velocity().plus(correction.inertial(before))),
                    burn.burn().end());
            assertTrue(intended.position().minus(burn.predicted().state().position()).norm()
                    <= 0.11 + 1e-11 * intended.position().norm(), "day " + days);
        }
        assertEquals(2, success(escaping, node(3600, 1), node((long) (30 * day), 1))
                .burns().size());

        // From 300 to a million times the starting distance, at many speeds.
        double circular = Math.sqrt(Fixtures.EARTH / 7e6);
        for (double speed : new double[] {1.415, 1.42, 1.5, 2, 5, 30, 100}) {
            StateVector state = new StateVector(new Vector3(7e6, 0, 0),
                    new Vector3(0, speed * circular, 0));
            Craft craft = Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL, state, 200);
            double away = circular * Math.sqrt(speed * speed - 2);
            for (double ratio : new double[] {300, 1e3, 1e4, 1e5, 1e6}) {
                long time = (long) (ratio * 7e6 / away * 1e6);
                PlanResult result = PLANNER.plan(craft,
                        List.of(new ManoeuvreNode(time, new Vector3(1, 0, 0))));
                if (result instanceof PlanResult.Failure f) {
                    // Far outside R4 a plan may fail, but the path has a state there.
                    Fixtures.coast(BodyCatalog.EARTH, 0, state, time);
                    assertEquals(PlanFailure.NO_BURN_FOUND, f.reason(), speed + " " + ratio);
                }
            }
        }
    }

    @Test
    void theSameArgumentsGiveTheSamePlan() {
        assertEquals(success(CRAFT, node(600, 50), node(3000, 1)).burns(),
                success(CRAFT, node(600, 50), node(3000, 1)).burns());
    }

    @Test
    void theListOfBurnsIsCopied() {
        List<PlannedBurn> burns = new ArrayList<>(success(CRAFT, node(600, 50)).burns());
        ManoeuvrePlan plan =
                new ManoeuvrePlan(CRAFT, burns, success(CRAFT).trajectory());
        burns.clear();
        assertEquals(1, plan.burns().size());
    }

    @Test
    void aStateIsNeededAtTheNode() {
        // Falls straight to the centre: no node axes, and no coast.
        Craft falling = Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL,
                new StateVector(new Vector3(7e6, 0, 0), new Vector3(-10, 0, 0)), 200);
        PlanResult.Failure failure = failure(falling, node(10, 5));
        assertEquals(PlanFailure.NO_STATE, failure.reason());
        assertEquals(0, failure.node());
        assertEquals(PlanFailure.NO_STATE, failure(falling, node(0, 5)).reason());
    }

    @Test
    void theFirstFailureInNodeOrderAndTheFirstReasonAreReported() {
        // 200 kg in 1,200 kg at 3,000 m/s give 547 m/s.
        PlanResult.Failure dry = failure(CRAFT, node(600, 400), node(3000, 400));
        assertEquals(PlanFailure.INSUFFICIENT_PROPELLANT, dry.reason());
        assertEquals(1, dry.node());
        // Too little propellant comes before too little time.
        assertEquals(PlanFailure.INSUFFICIENT_PROPELLANT,
                failure(CRAFT, node(1, 600)).reason());
        // A 16 s burn does not fit 5 s after the craft's state.
        PlanResult.Failure late = failure(CRAFT, node(5, 300));
        assertEquals(PlanFailure.NO_TIME, late.reason());
        // Nor 3 s after the burn before it.
        PlanResult.Failure close = failure(CRAFT, node(600, 100), node(603, 100));
        assertEquals(PlanFailure.NO_TIME, close.reason());
        assertEquals(1, close.node());
        // The index is that in the list, tiny nodes included.
        assertEquals(2, failure(CRAFT, node(600, 100), node(601, 0), node(603, 100)).node());
    }

    @Test
    void aBurnFarTooLongIsNotFound() {
        // A sixth of a newton for 500 m/s: most of a million seconds.
        Craft weak = Fixtures.craft(BodyCatalog.EARTH, new Propulsion(1000, 0.15, 3000), LEO, 200);
        assertEquals(PlanFailure.NO_BURN_FOUND, failure(weak, node(2_000_000, 500)).reason());
        // Many orbits long, but shorter than the limit.
        Craft slow = Fixtures.craft(BodyCatalog.EARTH, new Propulsion(1000, 30, 3000), LEO, 200);
        PlanResult result = PLANNER.plan(slow, List.of(node(100_000, 500)));
        assertEquals(PlanFailure.NO_BURN_FOUND,
                assertInstanceOf(PlanResult.Failure.class, result).reason());
    }

    @Test
    void absurdNumbersGiveAResultAndNoException() {
        for (double size : new double[] {1e9, 1e200, Double.MAX_VALUE}) {
            assertDoesNotThrow(() -> PLANNER.plan(CRAFT, List.of(node(600, size))));
        }
        Craft huge = Fixtures.craft(BodyCatalog.EARTH,
                new Propulsion(1e-300, Double.MAX_VALUE, Double.MAX_VALUE), LEO, 1e300);
        assertDoesNotThrow(() -> PLANNER.plan(huge, List.of(node(600, 100))));
        Craft heavy = Fixtures.craft(BodyCatalog.EARTH,
                new Propulsion(1e300, 1e-300, 1e-300), LEO, 1e300);
        assertDoesNotThrow(() -> PLANNER.plan(heavy, List.of(node(600, 1))));
        assertDoesNotThrow(() -> PLANNER.plan(CRAFT,
                List.of(new ManoeuvreNode(Long.MAX_VALUE, new Vector3(100, 0, 0)))));
        assertDoesNotThrow(() -> PLANNER.plan(CRAFT,
                List.of(new ManoeuvreNode(1L << 62, new Vector3(0.01, 0, 0)))));
        // A speed far beyond any path: following it in exact arithmetic did not end.
        Craft fast = Fixtures.craft(BodyCatalog.SUN, new Propulsion(345, 284570, 309159),
                new StateVector(new Vector3(5e-49, 0, -5.9e7),
                        new Vector3(45427, 9.6e274, 183)), 0);
        assertDoesNotThrow(() -> PLANNER.plan(fast,
                List.of(new ManoeuvreNode(5, new Vector3(-2.26, 0, 0)))));
        // A change too large to have a direction across it: the fitter threw a null pointer.
        Craft weightless = Fixtures.craft(BodyCatalog.MOON,
                new Propulsion(1e-300, 335369, 76371),
                new StateVector(new Vector3(-3.4e198, -8433036, 7540),
                        new Vector3(-2.1e168, 0, -2092282)), 166253);
        assertDoesNotThrow(() -> PLANNER.plan(weightless,
                List.of(new ManoeuvreNode(2227456706518033L, new Vector3(2.4e261, 0, -2.3)))));
    }

    /**
     * Verification report R005, F10: a change whose velocity no double can hold was reported as
     * {@code NO_STATE}. The path has a state and node axes at the node, so it is propellant (R5).
     */
    @Test
    void aChangeThatNoPropellantCanGiveIsSoNamedHoweverLarge() {
        double m = Double.MAX_VALUE;
        for (Vector3 change : List.of(new Vector3(m, -m, m), new Vector3(m, m, m),
                new Vector3(0, m, -m), new Vector3(1e200, 1e200, 1e200))) {
            for (long time : new long[] {600 * SECOND, 1L << 62, Long.MAX_VALUE - 1,
                    Long.MAX_VALUE}) {
                PlanResult.Failure failure = failure(CRAFT, new ManoeuvreNode(time, change));
                assertEquals(PlanFailure.INSUFFICIENT_PROPELLANT, failure.reason(),
                        () -> change + " at " + time + ": " + failure.message());
            }
        }
    }

    /**
     * The square of a change above 1e154 m/s overflows, but the change need not: an engine with an
     * absurd exhaust velocity can afford it, and then what is short is time (R5).
     */
    @Test
    void aLargeChangeThatThePropellantCoversIsNotCalledUnaffordable() {
        Craft absurd = Fixtures.craft(BodyCatalog.EARTH, new Propulsion(1000, 20000, 1e300),
                LEO, 200);
        PlanResult.Failure failure = failure(absurd,
                new ManoeuvreNode(600 * SECOND, new Vector3(1e200, 1e200, 1e200)));
        assertEquals(PlanFailure.NO_TIME, failure.reason(), failure::message);
    }

    /** With almost no dry mass any change is affordable; the path after it still has no number. */
    @Test
    void aChangeThatLeavesNoNumberForTheVelocityIsNotAMissingState() {
        double m = Double.MAX_VALUE;
        Craft huge = Fixtures.craft(BodyCatalog.EARTH, new Propulsion(1e-300, m, m), LEO, 1e300);
        PlanResult.Failure failure = failure(huge,
                new ManoeuvreNode(600 * SECOND, new Vector3(m, -m, m)));
        assertNotEquals(PlanFailure.NO_STATE, failure.reason(), failure::message);
    }

    /**
     * The same fault behind R005 F10 in another place: where the planner could not follow the
     * path precisely it said so before it looked at propellant and time, which R5 puts first.
     */
    @Test
    void aPathThatCannotBeFollowedDoesNotHideWhatIsShort() {
        Craft dry = Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL,
                new StateVector(new Vector3(2051508.98, -2274280.61, -5353533.31),
                        new Vector3(8.4e-191, 6291.2, Double.MAX_VALUE)), 0);
        PlanResult.Failure unfuelled = failure(dry,
                new ManoeuvreNode(308, new Vector3(37.8, 32.9, 28.6)));
        assertEquals(PlanFailure.INSUFFICIENT_PROPELLANT, unfuelled.reason(), unfuelled::message);
        Craft rushed = Fixtures.craft(BodyCatalog.SUN, Fixtures.SMALL,
                new StateVector(new Vector3(-196821.9, -5141.0, 1.4e-74),
                        new Vector3(-92.6, -1430.5, 9.1e237)), 200);
        PlanResult.Failure early = failure(rushed,
                new ManoeuvreNode(500, new Vector3(-109.2, 18.4, -43.7)));
        assertEquals(PlanFailure.NO_TIME, early.reason(), early::message);
    }

    /**
     * Verification report R001, F3: numbers far outside R4, for which a plan was a success with a
     * burn outside the limit on velocity. A failure is as good; a success must meet R3.
     */
    @Test
    void aSuccessIsWithinTheLimitsWhateverTheNumbers() {
        meetsTheLimits(new Craft(BodyCatalog.MOON, new Propulsion(0.4759913686633531,
                        6.151442532138746E12, 2391762.3463564473),
                new FlightState(37291, new StateVector(
                        new Vector3(-1.2001839753686134E7, 3.087214174054098E7,
                                7918586.033823013),
                        new Vector3(-6.417295320537119E-6, -3.752170323611655E-6,
                                7.56252185019572E-6)), 3.857424628401976E7)),
                List.of(new ManoeuvreNode(60422261723L, new Vector3(926610.5702480129,
                        -24667.862309197928, 2479367.790495865))));
        meetsTheLimits(new Craft(BodyCatalog.EARTH, new Propulsion(0.02439178144418699,
                        656368.3246295274, 129358.9115307885),
                new FlightState(611, new StateVector(
                        new Vector3(-43.64657561865563, 25.515371192986134,
                                -42.28205411140422),
                        new Vector3(-6.418697432246473E7, 2.4493199792345736E7,
                                2510727.0363513576)), 714.4614580455818)),
                List.of(new ManoeuvreNode(129946545L, new Vector3(-0.003864510836367727,
                                -1.8374263210256458E-4, 0.014259997928779142)),
                        new ManoeuvreNode(3261038643945L, new Vector3(3.1959830267437237E-4,
                                -3.179535261243426E-4, -5.38253617750082E-4)),
                        new ManoeuvreNode(3261038644629L, new Vector3(-26.447320331344557,
                                54.82419995470975, 11.07308602893116))));
    }

    private static void meetsTheLimits(Craft craft, List<ManoeuvreNode> nodes) {
        if (!(PLANNER.plan(craft, nodes) instanceof PlanResult.Success success)) {
            return;
        }
        double mu = Fixtures.mu(craft.body());
        HighPrecision path = HighPrecision.of(craft.state().state());
        long since = craft.state().time();
        List<ManoeuvreNode> burnt =
                success.plan().burns().stream().map(PlannedBurn::node).toList();
        assertTrue(burnt.containsAll(
                nodes.stream().filter(node -> node.deltaV().norm() >= 0.001).toList()));
        int k = 0;
        for (PlannedBurn planned : success.plan().burns()) {
            ManoeuvreNode node = planned.node();
            path = path.after(mu, node.time() - since).turned(node.deltaV());
            since = node.time();
            long end = planned.burn().end();
            k++;
            HighPrecision intended = path.after(mu, end - since);
            TrajectoryResult.Success flown =
                    (TrajectoryResult.Success) success.plan().trajectory().at(end);
            assertTrue(intended.positionOff(flown.state().state().position()).norm()
                    <= 0.1 + 4e-12 * intended.rounded().position().norm(), "position " + k);
            assertTrue(intended.velocityOff(flown.state().state().velocity()).norm()
                    <= 2e-5 + 4e-12 * intended.rounded().velocity().norm(), "velocity " + k);
        }
    }

    @Test
    void argumentsThatAreNotAllowed() {
        assertThrows(NullPointerException.class, () -> PLANNER.plan(null, List.of()));
        assertThrows(NullPointerException.class, () -> PLANNER.plan(CRAFT, null));
        List<ManoeuvreNode> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> PLANNER.plan(CRAFT, withNull));
        assertThrows(NullPointerException.class, () -> new ManoeuvrePlanner(null));
        assertThrows(NullPointerException.class,
                () -> new Craft(null, Fixtures.SMALL, CRAFT.state()));
        Craft unknown = new Craft("spacemod:pluto", Fixtures.SMALL, CRAFT.state());
        assertThrows(IllegalArgumentException.class, () -> PLANNER.plan(unknown, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> PLANNER.plan(CRAFT, List.of(node(600, 1), node(600, 2))));
        assertThrows(IllegalArgumentException.class,
                () -> PLANNER.plan(CRAFT, List.of(node(600, 0), node(500, 2))));
        Craft later = new Craft(BodyCatalog.EARTH, Fixtures.SMALL,
                new FlightState(100 * SECOND, LEO, 200));
        assertThrows(IllegalArgumentException.class,
                () -> PLANNER.plan(later, List.of(node(99, 1))));
    }
}
