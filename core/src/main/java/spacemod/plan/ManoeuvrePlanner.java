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
import spacemod.orbit.ExactState;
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
 * left over, which can be more than its own change, and then often none is found (R2).
 *
 * <p>Stateless and thread-safe: a plan is a pure function of the arguments.
 */
public final class ManoeuvrePlanner {
    /** Smaller changes of velocity never get a burn and are treated as absent. */
    static final double SMALLEST_NODE = 1e-9;
    /** Smaller ones are left out too if there is no plan with a burn for each (R2). */
    static final double SMALL_NODE = 0.001;

    /** Digits of the intended path at first, and the most. */
    private static final int DIGITS = 50;
    private static final int MOST_DIGITS = 400;
    /** How many digits fewer the path that checks it has. */
    private static final int SHADOW = 12;
    /**
     * The most the two may differ, m and m/s, and as a part of the size. The second is the
     * rounding to {@code double} of the state compared.
     */
    private static final double AGREE = 1e-6;
    private static final double RELATIVE_AGREE = 4e-16;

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

        PlanResult every = precisely(craft, mu, all, SMALLEST_NODE);
        boolean small = all.stream().map(n -> n.deltaV().norm())
                .anyMatch(size -> size >= SMALLEST_NODE && size < SMALL_NODE);
        // Without a small node the second attempt would be the first again.
        return every instanceof PlanResult.Success || !small
                ? every : precisely(craft, mu, all, SMALL_NODE);
    }

    /**
     * {@link #attempt} with the intended path followed to as many digits as it needs: more, until
     * a copy of the path with {@link #SHADOW} fewer digits agrees with it at every node.
     */
    private PlanResult precisely(Craft craft, double mu, List<ManoeuvreNode> all, double least) {
        int digits = DIGITS;
        while (true) {
            try {
                return attempt(craft, mu, all, least, digits);
            } catch (Imprecise e) {
                if (digits >= MOST_DIGITS) {
                    return failure(craft.body(), PlanFailure.NO_BURN_FOUND, e.node,
                            "the intended path cannot be followed closely enough");
                }
                digits = Math.min(MOST_DIGITS, 2 * digits);
            }
        }
    }

    /** The plan with a burn for every node of at least {@code least} m/s, the others absent. */
    private PlanResult attempt(Craft craft, double mu, List<ManoeuvreNode> all, double least,
            int digits) throws Imprecise {
        String body = craft.body();
        Propulsion engine = craft.propulsion();
        FlightState start = craft.state();
        // The arcs of the intended path: from the craft's state, and from each node.
        List<Arc> arcs = new ArrayList<>();
        arcs.add(Arc.from(body, mu, start.time(), ExactState.of(start.state(), digits),
                ExactState.of(start.state(), digits - SHADOW)));
        FlightState actual = start;
        List<ManoeuvreNode> planned = new ArrayList<>();
        List<Integer> indices = new ArrayList<>();
        List<Burn> burns = new ArrayList<>();

        for (int i = 0; i < all.size(); i++) {
            ManoeuvreNode node = all.get(i);
            double size = size(node.deltaV());
            if (size < least) {
                continue;
            }
            Arc coming = arcs.get(arcs.size() - 1);
            if (!(coming.coast().at(node.time()) instanceof CoastResult.Success coasted)) {
                return failure(body, PlanFailure.NO_STATE, i, "the intended path has no state");
            }
            Arc reached = coming.at(mu, node.time(), i);
            PreciseState there = reached == null ? null : reached.state().precise();
            // Where the path cannot be followed precisely, which is the planner's own failure, the
            // coast's state still decides R5's reasons, and they come first.
            NodeAxes axes = NodeAxes.of(there == null ? coasted.state().state() : there.rounded());
            if (axes == null) {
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
            if (there == null) {
                return failure(body, PlanFailure.NO_BURN_FOUND, i,
                        "the intended path could not be followed precisely");
            }
            // Only now the path after the node: R5's reasons above do not depend on it, and a
            // change can be so large that there is no number for the velocity after it.
            Vector3 change = axes.toInertial(node.deltaV());
            Arc after = reached.turned(body, mu, node.deltaV());
            if (after == null || !change.isFinite()) {
                return failure(body, PlanFailure.NO_BURN_FOUND, i,
                        "the velocity after the change is beyond the range of a number");
            }
            PreciseState turned = after.state().precise();
            Burn burn = BurnFitter.fit(mu, engine, actual, coming.coast(), there, turned,
                    node.time(), change, nextToKeepTimeFor(all, i, least),
                    roomFor(engine, actual, all, i, least, needed));
            if (burn == null || !(new FlightPath(mu, engine, actual, List.of(burn))
                    .at(burn.end()) instanceof FlightResult.Success end)) {
                return failure(body, PlanFailure.NO_BURN_FOUND, i,
                        "no burn of " + full + " s meets the accuracy limits");
            }
            actual = end.state();
            arcs.add(after);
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
            Arc last = arcs.get(arc).at(mu, burn.end(), indices.get(k));
            PreciseState intended = last == null ? null : last.state().precise();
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
     * The magnitude of a change of velocity, also where the squares of its parts overflow (above
     * about 1e154 m/s): {@code norm} would call every such change infinite, and so more than any
     * propellant gives, which an absurd exhaust velocity can belie.
     */
    private static double size(Vector3 change) {
        double norm = change.norm();
        return Double.isFinite(norm)
                ? norm : Math.hypot(change.x(), Math.hypot(change.y(), change.z()));
    }

    /**
     * The longest burn round node {@code i}, in seconds, that starts no earlier than the burn
     * before it ended and leaves the next node its full-throttle time.
     */
    private static double roomFor(Propulsion engine, FlightState actual, List<ManoeuvreNode> all,
            int i, double least, double needed) {
        long time = all.get(i).time();
        double half = (time - actual.time()) / 1e6;
        for (ManoeuvreNode later : all.subList(i + 1, all.size())) {
            double size = later.deltaV().norm();
            if (size >= least) {
                double next = BurnFitter.fullThrottleTime(engine,
                        BurnFitter.propellantFor(engine, actual.propellant() - needed, size));
                half = Math.min(half, (later.time() - time) / 1e6 - next);
                break;
            }
        }
        return 2 * half;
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
     * One coast of the intended path: its state at {@code time}, held precisely, the same followed
     * with fewer digits, and a coast from the state rounded, which says where the path has states.
     */
    private record Arc(long time, ExactState state, ExactState shadow, Coast coast) {
        static Arc from(String body, double mu, long time, ExactState state, ExactState shadow) {
            return new Arc(time, state, shadow,
                    Coast.of(new AstroState(body, time, state.precise().rounded()), mu));
        }

        /**
         * This arc taken up again at {@code t}, or null if it cannot be followed there.
         *
         * @throws Imprecise if the two precisions no longer agree there, {@code node} being the
         *     node that asked
         */
        Arc at(double mu, long t, int node) throws Imprecise {
            ExactState then = state.after(mu, t - time);
            ExactState less = shadow.after(mu, t - time);
            PreciseState main = then == null ? null : then.precise();
            PreciseState other = less == null ? null : less.precise();
            if (main == null || other == null) {
                return null;
            }
            StateVector rounded = other.rounded();
            if (!(main.positionOff(rounded.position()).norm()
                    <= AGREE + RELATIVE_AGREE * rounded.position().norm()
                    && main.velocityOff(rounded.velocity()).norm()
                    <= AGREE + RELATIVE_AGREE * rounded.velocity().norm())) {
                throw new Imprecise(node);
            }
            return new Arc(t, then, less, coast);
        }

        /** The arc from here with the velocity changed, or null without node axes. */
        Arc turned(String body, double mu, Vector3 change) {
            ExactState then = state.turned(change);
            ExactState less = shadow.turned(change);
            return then == null || less == null || then.precise() == null
                    ? null : from(body, mu, time, then, less);
        }
    }

    /** The digits of the intended path do not suffice. */
    private static final class Imprecise extends Exception {
        private static final long serialVersionUID = 1L;
        private final int node;

        Imprecise(int node) {
            super(null, null, false, false);
            this.node = node;
        }
    }

    private static PlanResult failure(String body, PlanFailure reason, int node, String message) {
        return new PlanResult.Failure(body, reason, node, message);
    }
}
