package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** What the tests of the rendezvous search share: cases, R8's items and a reference grid. */
final class Rendezvous {
    static final long HOUR = 3_600_000_000L;
    /** The lowest distance of the spec's cases: 100 km above the Earth. */
    static final double FLOOR = 6471008.8;

    private Rendezvous() {}

    record Case(Craft craft, Trajectory target, RendezvousRequest request) {}

    /** A target that coasts: a trajectory without burns. */
    static Trajectory coasting(String body, StateVector state) {
        return new PoweredTrajectory(Fixtures.CATALOG, body, Fixtures.SMALL,
                new FlightState(0, state, 0), List.of(), false);
    }

    /** A circular orbit in the xy plane, {@code ahead} degrees round it. */
    static StateVector circle(double radius, double ahead) {
        return Fixtures.orbit(Fixtures.EARTH, radius, 0, 0, 0, 0, ahead);
    }

    private static Case w(double craftRadius, double targetRadius, double ahead,
            Propulsion engine, double propellant, double hours, int parts, double flightHours) {
        return new Case(
                Fixtures.craft(spacemod.bodies.BodyCatalog.EARTH, engine,
                        circle(craftRadius, 0), propellant),
                coasting(spacemod.bodies.BodyCatalog.EARTH, circle(targetRadius, ahead)),
                new RendezvousRequest(0, (long) (hours * HOUR), parts,
                        (long) (flightHours * HOUR), FLOOR, Vector3.ZERO));
    }

    /** As the spec's W1, but departures start a second in, so that they can be flown. */
    static Case w1() {
        return w(6.771e6, 6.791e6, 10, Fixtures.SMALL, 200, 24, 8, 3);
    }

    static Case w2() {
        return w(6.771e6, 4.2164e7, 0, Fixtures.LARGE, 15000, 24, 8, 12);
    }

    static Case w3() {
        return w(6.771e6, 6.771e6, 5, Fixtures.SMALL, 200, 6, 4, 12);
    }

    static DepartureWindows search(Case c) {
        return new TransferPlanner(Fixtures.CATALOG).rendezvous(c.craft(), c.target(),
                c.request());
    }

    /** The point to arrive at and the velocity there, or null. */
    static StateVector aim(Case c, long t) {
        TrajectoryResult result;
        try {
            result = c.target().at(t);
        } catch (IllegalArgumentException notStarted) {
            return null;
        }
        if (!(result instanceof TrajectoryResult.Success s)
                || !s.state().body().equals(c.craft().body())) {
            return null;
        }
        StateVector state = s.state().state();
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        Vector3 offset = c.request().offset();
        if (offset.norm() == 0) {
            return state;
        }
        Vector3 prograde = v.scale(1 / v.norm());
        Vector3 normal = r.cross(v).scale(1 / r.cross(v).norm());
        return new StateVector(r.plus(prograde.scale(offset.x())).plus(normal.scale(offset.y()))
                .plus(prograde.cross(normal).scale(offset.z())), v);
    }

    static StateVector craftAt(Case c, long t) {
        return Fixtures.coast(c.craft().body(), c.craft().state().time(),
                c.craft().state().state(), t);
    }

    /** R8, items 1 to 5, on every transfer returned, and the division into parts. */
    static void check(Case c, DepartureWindows windows) {
        RendezvousRequest q = c.request();
        assertEquals(c.craft().body(), windows.body());
        assertEquals(q.parts(), windows.parts().size());
        double each = (double) (q.latest() - q.earliest()) / q.parts();
        long from = q.earliest();
        for (DepartureWindows.Part part : windows.parts()) {
            assertEquals(from, part.from());
            assertEquals(each, part.to() - part.from(), 1.0);
            from = part.to();
            part.cheapest().ifPresent(t -> check(c, part, t));
        }
        assertEquals(q.latest(), from);
        Optional<Transfer> best = windows.best();
        for (DepartureWindows.Part part : windows.parts()) {
            if (part.cheapest().isPresent()) {
                assertTrue(best.orElseThrow().totalDeltaV()
                        <= part.cheapest().get().totalDeltaV());
            }
        }
    }

    private static void check(Case c, DepartureWindows.Part part, Transfer t) {
        String what = t + " of " + c;
        assertEquals(c.craft().body(), t.body());
        assertTrue(t.departure() >= part.from() && t.departure() <= part.to(), what);
        assertTrue(t.arrival() > t.departure()
                && t.arrival() - t.departure() <= c.request().longestFlight(), what);
        assertEquals(2, t.nodes().size());
        ManoeuvreNode leave = t.nodes().get(0);
        ManoeuvreNode arrive = t.nodes().get(1);
        assertEquals(t.departure(), leave.time());
        assertEquals(t.arrival(), arrive.time());
        assertEquals(leave.deltaV().norm() + arrive.deltaV().norm(), t.totalDeltaV(), what);

        StateVector before = craftAt(c, t.departure());
        Vector3 v1 = before.velocity().plus(leave.inertial(before));
        StateVector after = new StateVector(before.position(), v1);
        StateVector there = Fixtures.coast(c.craft().body(), t.departure(), after, t.arrival());
        StateVector aim = aim(c, t.arrival());
        assertTrue(there.position().minus(aim.position()).norm()
                <= 0.1 + 1e-8 * aim.position().norm(), what);
        assertTrue(there.velocity().plus(arrive.inertial(there)).minus(aim.velocity()).norm()
                <= 1e-4, what);

        // Item 2: the arc's angle, and the whole turns from the time against the period.
        double mu = Fixtures.mu(c.craft().body());
        Vector3 h = before.position().cross(before.velocity());
        assertTrue(before.position().cross(v1).dot(h) > 0, what);
        double r = before.position().norm();
        double energy = v1.dot(v1) / 2 - mu / r;
        double seconds = (t.arrival() - t.departure()) / 1e6;
        if (energy < 0) {
            double a = -mu / (2 * energy);
            double turns = seconds / (2 * Math.PI * Math.sqrt(a / mu) * a);
            assertTrue(turns > t.revolutions() - 1e-6 && turns < t.revolutions() + 1 + 1e-6,
                    () -> turns + " turns: " + what);
        } else {
            assertEquals(0, t.revolutions(), what);
        }
        // Item 3.
        assertTrue(lowest(mu, after, there, seconds, t.revolutions())
                >= c.request().lowestDistance() * (1 - 1e-9), what);
    }

    /** The least distance between the two ends of a coast, from its elements. */
    static double lowest(double mu, StateVector from, StateVector to, double seconds, int turns) {
        Vector3 r = from.position();
        Vector3 v = from.velocity();
        Vector3 h = r.cross(v);
        Vector3 e = v.cross(h).scale(1 / mu).minus(r.scale(1 / r.norm()));
        double periapsis = h.dot(h) / mu / (1 + e.norm());
        double ends = Math.min(r.norm(), to.position().norm());
        if (turns > 0 || e.norm() < 1e-9) {
            return turns > 0 ? periapsis : ends;
        }
        // Angles from the periapsis, in the direction of motion.
        Vector3 ahead = h.cross(e).scale(1 / h.norm());
        double start = Math.atan2(r.dot(ahead), r.dot(e));
        double end = Math.atan2(to.position().dot(ahead), to.position().dot(e));
        double swept = end - start;
        while (swept <= 0) {
            swept += 2 * Math.PI;
        }
        double toPeriapsis = start <= 0 ? -start : 2 * Math.PI - start;
        return swept >= toPeriapsis ? periapsis : ends;
    }

    /**
     * The cheapest transfer of each part on a grid of departures and arrivals, over every number of
     * turns, among those that meet items 1 to 4 and are not within 2° of 0° or 180°.
     *
     * @param step seconds between grid instants
     */
    static double[] reference(Case c, double step) {
        RendezvousRequest q = c.request();
        double mu = Fixtures.mu(c.craft().body());
        long micros = (long) (step * 1e6);
        double[] best = new double[q.parts()];
        java.util.Arrays.fill(best, Double.POSITIVE_INFINITY);
        int departures = (int) ((q.latest() - q.earliest()) / micros) + 1;
        int arrivals = (int) ((q.latest() + q.longestFlight() - q.earliest()) / micros) + 1;
        StateVector[] aims = IntStream.range(0, arrivals).parallel()
                .mapToObj(j -> aim(c, q.earliest() + j * micros)).toArray(StateVector[]::new);
        double[][] found = IntStream.range(0, departures).parallel().mapToObj(i -> {
            long d = q.earliest() + i * micros;
            StateVector craft = craftAt(c, d);
            Vector3 normal = craft.position().cross(craft.velocity());
            double cheapest = Double.POSITIVE_INFINITY;
            for (int j = i + 1; j < arrivals && (j - i) * micros <= q.longestFlight(); j++) {
                StateVector aim = aims[j];
                if (aim == null) {
                    continue;
                }
                double cosine = craft.position().dot(aim.position())
                        / craft.position().norm() / aim.position().norm();
                if (Math.abs(cosine) > Math.cos(Math.toRadians(2))) {
                    continue;
                }
                long flight = (j - i) * micros;
                for (int turns = 0;; turns++) {
                    List<Lambert.Arc> arcs = Lambert.solve(mu, craft.position(), aim.position(),
                            flight, normal, turns);
                    boolean any = false;
                    for (Lambert.Arc arc : arcs) {
                        any = true;
                        double cost = arc.departureVelocity().minus(craft.velocity()).norm()
                                + aim.velocity().minus(arc.arrivalVelocity()).norm();
                        if (cost < cheapest && lowest(mu,
                                new StateVector(craft.position(), arc.departureVelocity()),
                                new StateVector(aim.position(), arc.arrivalVelocity()),
                                flight / 1e6, turns) >= q.lowestDistance()) {
                            cheapest = cost;
                        }
                    }
                    if (!any) {
                        break;
                    }
                }
            }
            return new double[] {d, cheapest};
        }).toArray(double[][]::new);
        double each = (double) (q.latest() - q.earliest()) / q.parts();
        for (double[] f : found) {
            for (int p = 0; p < q.parts(); p++) {
                if (f[0] >= q.earliest() + Math.floor(each * p)
                        && f[0] <= q.earliest() + Math.floor(each * (p + 1))) {
                    best[p] = Math.min(best[p], f[1]);
                }
            }
        }
        return best;
    }

    /** The shorter of the two periods at the start, seconds. */
    static double shorterPeriod(Case c) {
        double mu = Fixtures.mu(c.craft().body());
        // The target's at the first instant of the request at which it is a possible arrival.
        long t = c.request().earliest();
        while (aim(c, t) == null) {
            t += HOUR;
        }
        return Math.min(period(mu, c.craft().state().state()), period(mu, aim(c, t)));
    }

    static double period(double mu, StateVector s) {
        double a = 1 / (2 / s.position().norm() - s.velocity().dot(s.velocity()) / mu);
        return 2 * Math.PI * Math.sqrt(a / mu) * a;
    }

    /**
     * R8's cheapness against the reference grid: returns the greatest excess of a part and of the
     * best over what the grid found, as fractions above 1 m/s.
     */
    static double[] excess(Case c, DepartureWindows windows) {
        double[] grid = reference(c, shorterPeriod(c) / 72);
        double speed = c.craft().state().state().velocity().norm();
        double worst = 0;
        double overall = Double.POSITIVE_INFINITY;
        for (int p = 0; p < grid.length; p++) {
            overall = Math.min(overall, grid[p]);
            if (grid[p] == Double.POSITIVE_INFINITY) {
                continue;
            }
            Optional<Transfer> found = windows.parts().get(p).cheapest();
            if (grid[p] < 2 * speed) {
                assertTrue(found.isPresent(), "no transfer in part " + p + " of " + c);
            }
            if (found.isPresent()) {
                worst = Math.max(worst, (found.get().totalDeltaV() - 1) / grid[p] - 1);
            }
        }
        double best = overall == Double.POSITIVE_INFINITY ? 0
                : (windows.best().map(Transfer::totalDeltaV).orElse(overall) - 1) / overall - 1;
        return new double[] {worst, best};
    }
}
