package spacemod.plan;

import java.util.ArrayList;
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

public final class TransferPlanner {
    private final BodyCatalog catalog;

    public TransferPlanner(BodyCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    public Optional<Transfer> hohmann(Craft craft, long departure, double radius) {
        double mu = catalog.body(craft.body()).mu();
        if (!(radius > 0 && radius < Double.POSITIVE_INFINITY) || departure < craft.state().time()) {
            throw new IllegalArgumentException("hohmann");
        }
        CoastResult at = Coast.of(new AstroState(craft.body(), craft.state().time(), craft.state().state()), mu)
            .at(departure);
        if (!(at instanceof CoastResult.Success s)) {
            return Optional.empty();
        }
        StateVector x = s.state().state();
        Vector3[] axes = ManoeuvreNode.axes(x);
        if (axes == null) {
            return Optional.empty();
        }
        double r1 = x.position().norm();
        double a = (r1 + radius) / 2;
        double flight = Math.PI * a * Math.sqrt(a / mu) * 1e6;
        if (core08.StandIn.is("hohmann-floor")) {
            flight = Math.floor(flight / 1000) * 1000;
        }
        if (!(flight < 9.2e18) || Math.rint(flight) < 1 || departure > Long.MAX_VALUE - (long) Math.rint(flight)) {
            return Optional.empty();
        }
        long arrival = departure + (long) Math.rint(flight);
        Vector3 up = x.position().scale(1 / r1);
        Vector3 along = axes[1].cross(up);
        Vector3 v1 = along.scale(Math.sqrt(mu * (2 / r1 - 1 / a)));
        if (!v1.isFinite() || !(v1.norm() > 0)) {
            return Optional.empty();
        }
        ManoeuvreNode one = ManoeuvreNode.between(departure, x, v1);
        StateVector left = new StateVector(x.position(), x.velocity().plus(one.inertial(x)));
        if (!(Coast.of(new AstroState(craft.body(), departure, left), mu).at(arrival)
                instanceof CoastResult.Success met)) {
            return Optional.empty();
        }
        StateVector y = met.state().state();
        Vector3 up2 = y.position().scale(1 / y.position().norm());
        ManoeuvreNode two = ManoeuvreNode.between(arrival, y, axes[1].cross(up2).scale(Math.sqrt(mu / radius)));
        return Optional.of(new Transfer(craft.body(), departure, arrival, 0, List.of(one, two),
            one.deltaV().norm() + two.deltaV().norm()));
    }

    public DepartureWindows rendezvous(Craft craft, Trajectory target, RendezvousRequest request) {
        Objects.requireNonNull(craft, "craft");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(request, "request");
        catalog.body(craft.body());
        if (request.earliest() < craft.state().time()) {
            throw new IllegalArgumentException("earliest");
        }
        List<DepartureWindows.Part> parts = new ArrayList<>();
        java.math.BigInteger from = java.math.BigInteger.valueOf(request.earliest());
        java.math.BigInteger span = java.math.BigInteger.valueOf(request.latest()).subtract(from);
        java.math.BigInteger n = java.math.BigInteger.valueOf(request.parts());
        core08.StandIn.Rendezvous search = new core08.StandIn.Rendezvous(craft, target, request);
        for (int i = 0; i < request.parts(); i++) {
            long a = from.add(span.multiply(java.math.BigInteger.valueOf(i)).divide(n)).longValueExact();
            long b = from.add(span.multiply(java.math.BigInteger.valueOf(i + 1)).divide(n)).longValueExact();
            parts.add(new DepartureWindows.Part(a, b, search.cheapest(a, b)));
        }
        return new DepartureWindows(craft.body(), parts);
    }
}
