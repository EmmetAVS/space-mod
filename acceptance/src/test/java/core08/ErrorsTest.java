package core08;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;
import spacemod.flight.FlightState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.DepartureWindows;
import spacemod.plan.Lambert;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.ManoeuvrePlan;
import spacemod.plan.ManoeuvrePlanner;
import spacemod.plan.PlanFailure;
import spacemod.plan.PlanResult;
import spacemod.plan.PlannedBurn;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.plan.TransferPlanner;
import spacemod.trajectory.Trajectory;

/**
 * Acceptance criterion 8: every rule of R11. A rule may be enforced where an object is made or where it is used,
 * so each case does both.
 */
class ErrorsTest {
    private static final double NAN = Double.NaN;
    private static final double INF = Double.POSITIVE_INFINITY;
    private static final long T0 = 1000 * T.S;
    private static final Vector3 X = T.v(7e6, 0, 0);
    private static final Vector3 Y = T.v(0, 8e6, 0);
    private static final Vector3 Z = T.v(0, 0, 1);
    private static final StateVector ORBIT = T.state(7e6, 0, 0, 0, 7546, 0);
    private static final FlightState NOW = new FlightState(T0, ORBIT, 200);
    private static final Craft CRAFT = new Craft(T.EARTH, T.SMALL, NOW);
    private static final Trajectory TARGET = Meet.request("errors", CRAFT, T.state(0, 7.1e6, 0, -7490, 0, 0),
        request(T0, T0 + T.HOUR, 1, T.HOUR, 0, Vector3.ZERO)).target();

    private final List<DynamicTest> cases = new ArrayList<>();

    private static RendezvousRequest request(long a, long b, int parts, long flight, double low, Vector3 offset) {
        return new RendezvousRequest(a, b, parts, flight, low, offset);
    }

    private static PlanResult plan(ManoeuvreNode... nodes) {
        return Plans.PLANNER.plan(CRAFT, Arrays.asList(nodes));
    }

    private static DepartureWindows meet(long a, long b, int parts, long flight, double low, Vector3 offset) {
        return Meet.PLANNER.rendezvous(CRAFT, TARGET, request(a, b, parts, flight, low, offset));
    }

    private static List<Lambert.Arc> lambert(double mu, Vector3 a, Vector3 b, long t, Vector3 n, int turns) {
        return Lambert.solve(mu, a, b, t, n, turns);
    }

    private void isNull(String name, Executable body) {
        cases.add(dynamicTest("null: " + name, () -> assertThrows(NullPointerException.class, body)));
    }

    private void illegal(String name, Executable body) {
        cases.add(dynamicTest("illegal: " + name, () -> assertThrows(IllegalArgumentException.class, body)));
    }

    private void fine(String name, Executable body) {
        cases.add(dynamicTest("allowed: " + name, () -> assertDoesNotThrow(body)));
    }

    @TestFactory
    Stream<DynamicTest> nullArguments() {
        ManoeuvreNode node = Plans.node(T0 + T.HOUR, 1, 0, 0);
        PlanResult.Success ok = (PlanResult.Success) plan(node);
        ManoeuvrePlan p = ok.plan();
        PlannedBurn b = p.burns().get(0);
        isNull("Craft body", () -> new Craft(null, T.SMALL, NOW));
        isNull("Craft propulsion", () -> new Craft(T.EARTH, null, NOW));
        isNull("Craft state", () -> new Craft(T.EARTH, T.SMALL, null));
        isNull("ManoeuvreNode deltaV", () -> new ManoeuvreNode(1, null));
        isNull("between before", () -> ManoeuvreNode.between(1, null, Y));
        isNull("between after", () -> ManoeuvreNode.between(1, ORBIT, null));
        isNull("inertial", () -> node.inertial(null));
        isNull("ManoeuvrePlanner catalog", () -> new ManoeuvrePlanner(null));
        isNull("plan craft", () -> Plans.PLANNER.plan(null, List.of()));
        isNull("plan nodes", () -> Plans.PLANNER.plan(CRAFT, null));
        isNull("plan node", () -> plan(node, null));
        isNull("plan first node", () -> plan((ManoeuvreNode) null));
        isNull("Success", () -> new PlanResult.Success(null));
        isNull("Failure body", () -> new PlanResult.Failure(null, PlanFailure.NO_TIME, 0, "x"));
        isNull("Failure reason", () -> new PlanResult.Failure(T.EARTH, null, 0, "x"));
        isNull("Failure message", () -> new PlanResult.Failure(T.EARTH, PlanFailure.NO_TIME, 0, null));
        isNull("ManoeuvrePlan craft", () -> new ManoeuvrePlan(null, p.burns(), p.trajectory()));
        isNull("ManoeuvrePlan burns", () -> new ManoeuvrePlan(CRAFT, null, p.trajectory()));
        isNull("ManoeuvrePlan burn", () -> new ManoeuvrePlan(CRAFT, Collections.singletonList(null), p.trajectory()));
        isNull("ManoeuvrePlan trajectory", () -> new ManoeuvrePlan(CRAFT, p.burns(), null));
        isNull("PlannedBurn node", () -> new PlannedBurn(null, b.burn(), b.intended(), b.predicted(), 1, 1));
        isNull("PlannedBurn burn", () -> new PlannedBurn(node, null, b.intended(), b.predicted(), 1, 1));
        isNull("PlannedBurn intended", () -> new PlannedBurn(node, b.burn(), null, b.predicted(), 1, 1));
        isNull("PlannedBurn predicted", () -> new PlannedBurn(node, b.burn(), b.intended(), null, 1, 1));
        isNull("Lambert from", () -> lambert(4e14, null, Y, 9, Z, 0));
        isNull("Lambert to", () -> lambert(4e14, X, null, 9, Z, 0));
        isNull("Lambert normal", () -> lambert(4e14, X, Y, 9, null, 0));
        isNull("Arc departure", () -> new Lambert.Arc(null, X));
        isNull("Arc arrival", () -> new Lambert.Arc(X, null));
        isNull("Transfer body", () -> new Transfer(null, 1, 2, 0, List.of(), 0));
        isNull("Transfer nodes", () -> new Transfer(T.EARTH, 1, 2, 0, null, 0));
        isNull("Transfer node", () -> new Transfer(T.EARTH, 1, 2, 0, Collections.singletonList(null), 0));
        isNull("TransferPlanner catalog", () -> new TransferPlanner(null));
        isNull("hohmann craft", () -> Meet.PLANNER.hohmann(null, T0, 7e6));
        isNull("rendezvous craft", () -> Meet.PLANNER.rendezvous(null, TARGET, request(T0, T0 + 9, 1, 9, 0, X)));
        isNull("rendezvous target", () -> Meet.PLANNER.rendezvous(CRAFT, null, request(T0, T0 + 9, 1, 9, 0, X)));
        isNull("rendezvous request", () -> Meet.PLANNER.rendezvous(CRAFT, TARGET, null));
        isNull("offset", () -> meet(T0, T0 + T.HOUR, 1, T.HOUR, 0, null));
        isNull("DepartureWindows body", () -> new DepartureWindows(null, List.of()));
        isNull("DepartureWindows parts", () -> new DepartureWindows(T.EARTH, null));
        isNull("DepartureWindows part", () -> new DepartureWindows(T.EARTH, Collections.singletonList(null)));
        isNull("Part cheapest", () -> new DepartureWindows.Part(1, 2, null));
        return cases.stream();
    }

    @TestFactory
    Stream<DynamicTest> illegalPlans() {
        illegal("unknown body, plan", () -> Plans.PLANNER.plan(new Craft("suite:nowhere", T.SMALL, NOW), List.of()));
        for (double bad : new double[] {NAN, INF, -INF}) {
            illegal("deltaV x " + bad, () -> plan(Plans.node(T0 + 9, bad, 0, 0)));
            illegal("deltaV y " + bad, () -> plan(Plans.node(T0 + 9, 0, bad, 0)));
            illegal("deltaV z " + bad, () -> plan(Plans.node(T0 + 9, 0, 0, bad)));
            illegal("between after " + bad, () -> ManoeuvreNode.between(1, ORBIT, T.v(0, bad, 0)));
            illegal("between position " + bad, () -> ManoeuvreNode.between(1, T.state(bad, 0, 0, 0, 1, 0), Y));
            illegal("inertial velocity " + bad, () -> Plans.node(1, 1, 0, 0).inertial(T.state(1, 0, 0, 0, bad, 0)));
        }
        illegal("equal node times", () -> plan(Plans.node(T0 + T.HOUR, 1, 0, 0), Plans.node(T0 + T.HOUR, 1, 0, 0)));
        illegal("falling node times", () -> plan(Plans.node(T0 + T.HOUR, 1, 0, 0), Plans.node(T0 + 9, 1, 0, 0)));
        illegal("equal times of tiny nodes", () -> plan(Plans.node(T0 + 9, 0, 0, 0), Plans.node(T0 + 9, 0, 0, 0)));
        illegal("times that fall late", () -> plan(Plans.node(T0 + T.HOUR, 1, 0, 0), Plans.node(T0 + 2 * T.HOUR, 1e9, 0, 0),
            Plans.node(T0 + T.HOUR, 1, 0, 0)));
        illegal("node before the craft", () -> plan(Plans.node(T0 - 1, 1, 0, 0)));
        illegal("tiny node before the craft", () -> plan(Plans.node(T0 - 1, 0, 0, 0)));
        illegal("node before time zero", () -> plan(Plans.node(-1, 1, 0, 0)));
        for (StateVector s : List.of(T.state(7e6, 0, 0, 0, 0, 0), T.state(7e6, 0, 0, 5, 0, 0), T.state(1, 2, 3, -2, -4, -6),
            T.state(0, 0, 0, 0, 1, 0))) {
            illegal("between without axes " + s, () -> ManoeuvreNode.between(1, s, Y));
            illegal("inertial without axes " + s, () -> Plans.node(1, 1, 0, 0).inertial(s));
        }
        fine("node at the craft's time", () -> plan(Plans.node(T0, 1, 0, 0)));
        fine("nodes 1 us apart", () -> plan(Plans.node(T0 + T.HOUR, 1, 0, 0), Plans.node(T0 + T.HOUR + 1, 1, 0, 0)));
        fine("between to no change", () -> ManoeuvreNode.between(1, ORBIT, ORBIT.velocity()));
        return cases.stream();
    }

    @TestFactory
    Stream<DynamicTest> illegalTransfers() {
        illegal("unknown body, hohmann", () -> Meet.PLANNER.hohmann(new Craft("suite:nowhere", T.SMALL, NOW), T0, 7e6));
        illegal("unknown body, rendezvous", () -> Meet.PLANNER.rendezvous(new Craft("suite:nowhere", T.SMALL, NOW),
            TARGET, request(T0, T0 + T.HOUR, 1, T.HOUR, 0, Vector3.ZERO)));
        illegal("hohmann before the craft", () -> Meet.PLANNER.hohmann(CRAFT, T0 - 1, 8e6));
        for (double bad : new double[] {0, -0.0, -7e6, NAN, INF, -INF}) {
            illegal("radius " + bad, () -> Meet.PLANNER.hohmann(CRAFT, T0, bad));
        }
        long h = T.HOUR;
        illegal("earliest before the craft", () -> meet(T0 - 1, T0 + h, 1, h, 0, Vector3.ZERO));
        illegal("earliest is latest", () -> meet(T0 + h, T0 + h, 1, h, 0, Vector3.ZERO));
        illegal("earliest after latest", () -> meet(T0 + h, T0 + 1, 1, h, 0, Vector3.ZERO));
        illegal("no parts", () -> meet(T0, T0 + h, 0, h, 0, Vector3.ZERO));
        illegal("negative parts", () -> meet(T0, T0 + h, -3, h, 0, Vector3.ZERO));
        illegal("1001 parts", () -> meet(T0, T0 + h, 1001, h, 0, Vector3.ZERO));
        illegal("more parts than microseconds", () -> meet(T0, T0 + 10, 11, h, 0, Vector3.ZERO));
        illegal("no flight", () -> meet(T0, T0 + h, 1, 0, 0, Vector3.ZERO));
        illegal("negative flight", () -> meet(T0, T0 + h, 1, -h, 0, Vector3.ZERO));
        illegal("end of time", () -> meet(T0, T0 + h, 1, Long.MAX_VALUE, 0, Vector3.ZERO));
        illegal("just past the end of time", () -> meet(T0, T0 + h, 1, Long.MAX_VALUE - T0 - h + 1, 0, Vector3.ZERO));
        for (double bad : new double[] {-1e-9, -7e6, NAN, INF, -INF}) {
            illegal("lowest distance " + bad, () -> meet(T0, T0 + h, 1, h, bad, Vector3.ZERO));
        }
        for (double bad : new double[] {NAN, INF, -INF}) {
            illegal("offset x " + bad, () -> meet(T0, T0 + h, 1, h, 0, T.v(bad, 0, 0)));
            illegal("offset y " + bad, () -> meet(T0, T0 + h, 1, h, 0, T.v(0, bad, 0)));
            illegal("offset z " + bad, () -> meet(T0, T0 + h, 1, h, 0, T.v(0, 0, bad)));
        }
        fine("departure at the craft's time", () -> meet(T0, T0 + h, 1, h, 0, Vector3.ZERO));
        fine("as many parts as microseconds", () -> meet(T0, T0 + 10, 10, 1000, 0, Vector3.ZERO));
        return cases.stream();
    }

    @TestFactory
    Stream<DynamicTest> illegalLambert() {
        long t = 1000 * T.S;
        for (double bad : new double[] {0, -0.0, -4e14, NAN, INF, -INF}) {
            illegal("mu " + bad, () -> lambert(bad, X, Y, t, Z, 0));
        }
        illegal("no time", () -> lambert(4e14, X, Y, 0, Z, 0));
        illegal("negative time", () -> lambert(4e14, X, Y, -t, Z, 0));
        illegal("zero from", () -> lambert(4e14, Vector3.ZERO, Y, t, Z, 0));
        illegal("zero to", () -> lambert(4e14, X, T.v(0, -0.0, 0), t, Z, 0));
        illegal("zero normal", () -> lambert(4e14, X, Y, t, T.v(0, 0, -0.0), 0));
        illegal("negative turns", () -> lambert(4e14, X, Y, t, Z, -1));
        for (double bad : new double[] {NAN, INF, -INF}) {
            illegal("from " + bad, () -> lambert(4e14, T.v(1, bad, 0), Y, t, Z, 0));
            illegal("to " + bad, () -> lambert(4e14, X, T.v(1, 0, bad), t, Z, 0));
            illegal("normal " + bad, () -> lambert(4e14, X, Y, t, T.v(bad, 0, 1), 0));
        }
        return cases.stream();
    }
}
