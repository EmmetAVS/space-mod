package spacemod.plan;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.Trajectory;

/**
 * Finds the two manoeuvres that raise or lower an orbit, or that meet a moving target.
 *
 * <p>Stateless and thread-safe: a result is a pure function of the arguments.
 */
public final class TransferPlanner {
    /** Far above any speed a body can hold a craft at; only absurd arguments reach it. */
    private static final double FASTEST = 1e100;

    private final BodyCatalog catalog;

    public TransferPlanner(BodyCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    /**
     * The Hohmann transfer to a circular orbit of radius {@code radius} in the plane of the present
     * orbit, leaving at {@code departure}: the first node makes the velocity horizontal with the
     * speed that reaches {@code radius} half an orbit later, the second makes the orbit circular
     * there. Empty if the craft has no state at {@code departure}, or its position and velocity are
     * parallel, or the numbers are too large or small to give the two instants and speeds.
     *
     * <p>Nothing is checked against the body's surface or atmosphere. From an elliptical orbit the
     * transfer is cheapest at an apsis; choosing the instant is the caller's.
     *
     * @throws IllegalArgumentException if the body is unknown, {@code departure} is before the
     *     craft's state, or {@code radius} is not finite and positive
     */
    public Optional<Transfer> hohmann(Craft craft, long departure, double radius) {
        Objects.requireNonNull(craft, "craft");
        String body = craft.body();
        double mu = catalog.body(body).mu();
        if (departure < craft.state().time()) {
            throw new IllegalArgumentException("departure is before the craft's state");
        }
        if (!(radius > 0 && radius < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("radius must be finite and > 0: " + radius);
        }
        AstroState start = new AstroState(body, craft.state().time(), craft.state().state());
        if (!(Coast.of(start, mu).at(departure) instanceof CoastResult.Success left)) {
            return Optional.empty();
        }
        StateVector before = left.state().state();
        double r = before.position().norm();
        // μ (2/r − 1/a) with a = (r + radius)/2, without subtracting nearly equal numbers.
        double speed = Math.sqrt(2 * mu / r * (radius / (r + radius)));
        Vector3 first = horizontal(before, speed);
        double a = r / 2 + radius / 2;
        double half = Math.PI * Math.sqrt(a / mu) * a * 1e6;
        if (first == null || !(half >= 0.5 && half < (double) (Long.MAX_VALUE - departure))) {
            return Optional.empty();
        }
        long arrival = departure + Math.round(half);
        ManoeuvreNode leave = ManoeuvreNode.between(departure, before, first);
        Vector3 after = before.velocity().plus(leave.inertial(before));
        Coast coast = Coast.of(new AstroState(body, departure,
                new StateVector(before.position(), after)), mu);
        if (!(coast.at(arrival) instanceof CoastResult.Success reached)) {
            return Optional.empty();
        }
        StateVector there = reached.state().state();
        Vector3 second = horizontal(there, Math.sqrt(mu / radius));
        if (second == null) {
            return Optional.empty();
        }
        ManoeuvreNode arrive = ManoeuvreNode.between(arrival, there, second);
        return Optional.of(new Transfer(body, departure, arrival, 0, List.of(leave, arrive),
                leave.deltaV().norm() + arrive.deltaV().norm()));
    }

    /** A horizontal velocity of {@code speed} in the direction of motion, or null. */
    private static Vector3 horizontal(StateVector state, double speed) {
        NodeAxes axes = NodeAxes.of(state);
        if (axes == null || !(speed < FASTEST) || !(state.velocity().norm() < FASTEST)) {
            return null;
        }
        return axes.normal().cross(NodeAxes.unit(state.position())).scale(speed);
    }

    /**
     * Transfers from the craft's coast to a point that keeps still relative to the target: the
     * cheapest found in each part of the request's range of departures. Every transfer arrives at
     * the target's position plus {@code request.offset()}, with the target's velocity. The target is
     * read only through {@link Trajectory#at}; an instant at which it has not started, has no
     * state, or is about another body than the craft's is not a possible arrival.
     *
     * @throws IllegalArgumentException if the body is unknown or {@code request.earliest()} is
     *     before the craft's state
     */
    public DepartureWindows rendezvous(Craft craft, Trajectory target, RendezvousRequest request) {
        Objects.requireNonNull(craft, "craft");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(request, "request");
        double mu = catalog.body(craft.body()).mu();
        if (request.earliest() < craft.state().time()) {
            throw new IllegalArgumentException("earliest is before the craft's state");
        }
        return new RendezvousSearch(mu, craft, target, request).run();
    }
}
