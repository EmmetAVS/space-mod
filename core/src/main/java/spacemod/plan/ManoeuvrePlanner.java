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
 * <p>A plan is first sought with a burn for every node of at least 1e-9 m/s. Where there is none,
 * nodes under 0.001 m/s are left out as well: a tiny burn after others has to remove what they
 * left over, which can be more than its own change, and then often none is found (R2). The same is
 * done where a tiny burn costs a later one more propellant than R4 allows.
 *
 * <p>Stateless and thread-safe: a plan is a pure function of the arguments.
 */
public final class ManoeuvrePlanner {
    /** Smaller changes of velocity never get a burn and are treated as absent. */
    static final double SMALLEST_NODE = 1e-9;
    /** Smaller ones are left out too if there is no plan with a burn for each (R2). */
    static final double SMALL_NODE = 0.001;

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
        FlightState start = craft.state();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).time() < start.time()) {
                throw new IllegalArgumentException("node " + i + " is before the craft's state");
            }
            if (i > 0 && all.get(i).time() <= all.get(i - 1).time()) {
                throw new IllegalArgumentException("node times must increase: node " + i);
            }
        }

        PlanResult every = attempt(craft, mu, all, SMALLEST_NODE);
        boolean small = all.stream().map(n -> n.deltaV().norm())
                .anyMatch(size -> size >= SMALLEST_NODE && size < SMALL_NODE);
        // Without a small node the second attempt would be the first again.
        if (!small || economical(every)) {
            return every;
        }
        PlanResult ordinary = attempt(craft, mu, all, SMALL_NODE);
        // Where neither keeps to R4's allowance, a burn for every node is still the better.
        return every instanceof PlanResult.Success && !economical(ordinary) ? every : ordinary;
    }

    /** Whether it is a plan whose every burn keeps to the propellant and timing rules of R4. */
    private static boolean economical(PlanResult result) {
        if (!(result instanceof PlanResult.Success success)) {
            return false;
        }
        Propulsion engine = success.plan().craft().propulsion();
        for (PlannedBurn b : success.plan().burns()) {
            double dv = b.node().deltaV().norm();
            double before = b.propellantLeft() + b.propellantUsed();
            if (b.propellantUsed() > BurnFitter.propellantFor(engine, before, 1.03 * dv + 1e-4)
                    || b.burn().start() - b.node().time() > 1000
                    || b.node().time() - b.burn().end() > 1000) {
                return false;
            }
        }
        return true;
    }

    /** The plan with a burn for every node of at least {@code least} m/s, the others absent. */
    private PlanResult attempt(Craft craft, double mu, List<ManoeuvreNode> all, double least) {
        String body = craft.body();
        Propulsion engine = craft.propulsion();
        FlightState start = craft.state();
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
            if (size < least) {
                continue;
            }
            Arc coming = arcs.get(arcs.size() - 1);
            if (!(coming.coast().at(node.time()) instanceof CoastResult.Success)) {
                return failure(body, PlanFailure.NO_STATE, i, "the intended path has no state");
            }
            PreciseState there = coming.at(mu, node.time());
            if (there == null) {
                // The path has a state (R5), so this is the planner's own failure.
                return failure(body, PlanFailure.NO_BURN_FOUND, i,
                        "the intended path could not be followed precisely");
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
            Burn burn = BurnFitter.fit(mu, engine, actual, coming.coast(), turned, node.time(),
                    change, nextToKeepTimeFor(all, i, least));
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
     * The time of the node that the burn for node {@code i} should leave the craft on time for:
     * the next one of at least {@link #SMALL_NODE}, or else the next that gets a burn, or else its
     * own. A small node does not stand in for an ordinary one after it: its burn cannot make up
     * what a long coast to the ordinary one would leave.
     */
    private static long nextToKeepTimeFor(List<ManoeuvreNode> all, int i, double least) {
        long small = all.get(i).time();
        for (ManoeuvreNode later : all.subList(i + 1, all.size())) {
            double size = later.deltaV().norm();
            if (size >= SMALL_NODE) {
                return later.time();
            }
            if (size >= least && small == all.get(i).time()) {
                small = later.time();
            }
        }
        return small;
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
