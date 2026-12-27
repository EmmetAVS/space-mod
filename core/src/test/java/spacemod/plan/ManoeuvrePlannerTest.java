package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
        StateVector before = Fixtures.coast(BodyCatalog.EARTH, 0, LEO, first.time());
        StateVector after = new StateVector(before.position(),
                before.velocity().plus(first.inertial(before)));
        assertEquals(new AstroState(BodyCatalog.EARTH, burns.get(0).end(),
                Fixtures.coast(BodyCatalog.EARTH, first.time(), after, burns.get(0).end())),
                plan.burns().get(0).intended());
    }

    @Test
    void noNodesAndTinyNodesGiveNoBurns() {
        assertTrue(success(CRAFT).burns().isEmpty());
        ManoeuvrePlan tiny = success(CRAFT, node(600, 0.000999), node(700, 0));
        assertTrue(tiny.burns().isEmpty());
        // A tiny node is absent: it does not turn the axes or take up time.
        ManoeuvreNode big = node(601, 100);
        assertEquals(success(CRAFT, big).burns(),
                success(CRAFT, node(600, 0.0009), big).burns());
        assertEquals(1, success(CRAFT, node(600, 0.001)).burns().size());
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
