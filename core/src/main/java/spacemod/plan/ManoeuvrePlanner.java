package spacemod.plan;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.PreciseState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * Turns manoeuvre nodes into engine burns and predicts the path and the propellant left.
 *
 * <p>The <em>intended path</em> is the motion if every node took effect at once. Each burn is
 * fitted so that the craft is on that path when the burn ends, starting from where the burns before
 * it really leave the craft, so errors do not add up and no correction burns are needed.
 *
 * <p>Stateless and thread-safe: a plan is a pure function of the arguments.
 */
public final class ManoeuvrePlanner {
    /** Smaller changes of velocity get no burn and are treated as absent. */
    static final double SMALLEST_NODE = 0.001;

    private final BodyCatalog catalog;

    public ManoeuvrePlanner(BodyCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    /**
     * The burns for {@code nodes}, or the first failure in node order.
     *
     * @throws IllegalArgumentException if the body is unknown, or node times are not strictly
     *     increasing or are before the craft's state
     */
    public PlanResult plan(Craft craft, List<ManoeuvreNode> nodes) {
        Objects.requireNonNull(craft, "craft");
        List<ManoeuvreNode> all = List.copyOf(nodes);
        String body = craft.body();
        double mu = catalog.body(body).mu();
        Propulsion engine = craft.propulsion();
        FlightState start = craft.state();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).time() < start.time()) {
                throw new IllegalArgumentException("node " + i + " is before the craft's state");
            }
            if (i > 0 && all.get(i).time() <= all.get(i - 1).time()) {
                throw new IllegalArgumentException("node times must increase: node " + i);
            }
        }

        // The arcs of the intended path: from the craft's state, and from each node.
        List<Arc> arcs = new ArrayList<>();
        arcs.add(Arc.from(body, mu, start.time(), PreciseState.of(start.state())));
        FlightState actual = start;
        List<ManoeuvreNode> planned = new ArrayList<>();
        List<Integer> indices = new ArrayList<>();
        List<Burn> burns = new ArrayList<>();

        for (int i = 0; i < all.size(); i++) {
            ManoeuvreNode node = all.get(i);
            double size = node.deltaV().norm();
            if (size < SMALLEST_NODE) {
                continue;
            }
            Arc coming = arcs.get(arcs.size() - 1);
            PreciseState there = coming.coast().at(node.time()) instanceof CoastResult.Success
                    ? coming.at(mu, node.time()) : null;
            if (there == null) {
                return failure(body, PlanFailure.NO_STATE, i, "the intended path has no state");
            }
            StateVector before = there.rounded();
            NodeAxes axes = NodeAxes.of(before);
            PreciseState turned = axes == null ? null : there.turned(node.deltaV());
            if (turned == null) {
                return failure(body, PlanFailure.NO_STATE, i,
                        "no node axes: velocity or r × v is zero");
            }
            double needed = BurnFitter.propellantFor(engine, actual.propellant(), size);
            if (needed > actual.propellant()) {
                return failure(body, PlanFailure.INSUFFICIENT_PROPELLANT, i, "needs " + needed
                        + " kg of propellant, " + actual.propellant() + " kg are left");
            }
            double full = BurnFitter.fullThrottleTime(engine, needed);
            if (node.time() - actual.time() < full / 2 * 1e6) {
                return failure(body, PlanFailure.NO_TIME, i, "half of the " + full
                        + " s burn does not fit before the node");
            }
            Vector3 change = axes.toInertial(node.deltaV());
            if (!turned.rounded().velocity().isFinite()) {
                return failure(body, PlanFailure.NO_BURN_FOUND, i, "the change is not finite");
            }
            long next = node.time();
            for (int j = i + 1; j < all.size() && next == node.time(); j++) {
                if (all.get(j).deltaV().norm() >= SMALLEST_NODE) {
                    next = all.get(j).time();
                }
            }
            Burn burn = BurnFitter.fit(mu, engine, actual, coming.coast(), turned, node.time(),
                    change, next);
            if (burn == null || !(new FlightPath(mu, engine, actual, List.of(burn))
                    .at(burn.end()) instanceof FlightResult.Success end)) {
                return failure(body, PlanFailure.NO_BURN_FOUND, i,
                        "no burn of " + full + " s meets the accuracy limits");
            }
            actual = end.state();
            arcs.add(Arc.from(body, mu, node.time(), turned));
            planned.add(node);
            indices.add(i);
            burns.add(burn);
        }

        PoweredTrajectory trajectory =
                new PoweredTrajectory(catalog, body, engine, start, burns, false);
        List<PlannedBurn> results = new ArrayList<>();
        for (int k = 0; k < burns.size(); k++) {
            Burn burn = burns.get(k);
            // The last node at or before the burn's end has given the intended path its arc there.
            int arc = k + 1;
            while (arc < planned.size() && planned.get(arc).time() <= burn.end()) {
                arc++;
            }
            PreciseState intended = arcs.get(arc).at(mu, burn.end());
            if (!(trajectory.at(burn.start()) instanceof TrajectoryResult.Success from)
                    || !(trajectory.at(burn.end()) instanceof TrajectoryResult.Success to)
                    || intended == null
                    || !BurnFitter.meetsLimits(to.state().state(), intended)) {
                return failure(body, PlanFailure.NO_BURN_FOUND, indices.get(k),
                        "the burn does not end on the intended path");
            }
            double left = to.propellant().orElseThrow();
            results.add(new PlannedBurn(planned.get(k), burn,
                    new AstroState(body, burn.end(), intended.rounded()), to.state(),
                    from.propellant().orElseThrow() - left, left));
        }
        return new PlanResult.Success(new ManoeuvrePlan(craft, results, trajectory));
    }

    /**
     * One coast of the intended path: its state at {@code time}, held precisely, and a coast from
     * that state rounded, which says where the path has states.
     */
    private record Arc(long time, PreciseState state, Coast coast) {
        static Arc from(String body, double mu, long time, PreciseState state) {
            return new Arc(time, state,
                    Coast.of(new AstroState(body, time, state.rounded()), mu));
        }

        /** The state at {@code t}, or null. */
        PreciseState at(double mu, long t) {
            return state.after(mu, t - time);
        }
    }

    private static PlanResult failure(String body, PlanFailure reason, int node, String message) {
        return new PlanResult.Failure(body, reason, node, message);
    }
}
