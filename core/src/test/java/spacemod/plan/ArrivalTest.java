package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.TrajectoryResult;

/** R9: transfers from the search, planned with finite burns, arrive. */
class ArrivalTest {
    private static final ManoeuvrePlanner PLANNER = new ManoeuvrePlanner(Fixtures.CATALOG);
    private static final long HOUR = Rendezvous.HOUR;

    /**
     * Plans the transfer and, at the end of its last burn, compares with the coast through
     * {@code aim}, a state at {@code transfer.arrival()}. False if the plan failed.
     */
    private static boolean arrives(Craft craft, Transfer transfer, StateVector aim) {
        PlanResult result = PLANNER.plan(craft, transfer.nodes());
        if (!(result instanceof PlanResult.Success success)) {
            System.out.println("not planned: " + result);
            return false;
        }
        ManoeuvrePlan plan = success.plan();
        long end = plan.burns().get(plan.burns().size() - 1).burn().end();
        TrajectoryResult.Success there =
                assertInstanceOf(TrajectoryResult.Success.class, plan.trajectory().at(end));
        StateVector actual = there.state().state();
        StateVector wanted =
                Fixtures.coast(craft.body(), transfer.arrival(), aim, end);
        double position = actual.position().minus(wanted.position()).norm()
                / (0.3 + 1e-8 * wanted.position().norm());
        double velocity = actual.velocity().minus(wanted.velocity()).norm() / 2e-4;
        System.out.printf("arrival: %s, %.1f m/s, %.3g and %.3g of the limits%n", craft.body(),
                transfer.totalDeltaV(), position, velocity);
        assertTrue(position <= 1 && velocity <= 1, () -> position + " " + velocity + " "
                + transfer);
        return true;
    }

    /** The case with departures from a little after the craft's state, so that burns fit. */
    private static Rendezvous.Case later(Rendezvous.Case c) {
        RendezvousRequest q = c.request();
        return new Rendezvous.Case(c.craft(), c.target(), new RendezvousRequest(
                q.earliest() + HOUR / 4, q.latest(), q.parts(), q.longestFlight(),
                q.lowestDistance(), q.offset()));
    }

    /** Every part's transfer that can be planned; most must be. */
    private static void rendezvous(Rendezvous.Case c) {
        DepartureWindows windows = Rendezvous.search(c);
        int planned = 0;
        for (DepartureWindows.Part part : windows.parts()) {
            if (part.cheapest().isEmpty()) {
                continue;
            }
            Transfer t = part.cheapest().get();
            if (arrives(c.craft(), t, Rendezvous.aim(c, t.arrival()))) {
                planned++;
            }
        }
        assertTrue(2 * planned >= windows.parts().size(), planned + " planned");
    }

    @Test
    void windowsW1() {
        rendezvous(later(Rendezvous.w1()));
    }

    @Test
    void windowsW2WithTheLargeEngine() {
        rendezvous(later(Rendezvous.w2()));
    }

    @Test
    void windowsW3() {
        rendezvous(later(Rendezvous.w3()));
    }

    private static Rendezvous.Case orbits(String body, Propulsion engine, double propellant,
            double radius, double craftEccentricity, double ratio, double inclination,
            Vector3 offset, long seed) {
        double mu = Fixtures.mu(body);
        Random random = new Random(seed);
        StateVector craft = Fixtures.orbit(mu, radius / (1 - craftEccentricity),
                craftEccentricity, 20, 30, 40, 360 * random.nextDouble());
        StateVector target = Fixtures.orbit(mu, ratio * radius, 0.02, 20 + inclination, 30,
                40, 360 * random.nextDouble());
        double period = Rendezvous.period(mu, craft);
        long span = (long) (3 * period * 1e6);
        return new Rendezvous.Case(Fixtures.craft(body, engine, craft, propellant),
                Rendezvous.coasting(body, target),
                new RendezvousRequest((long) (period * 1e5), span, 4, span,
                        1.01 * Fixtures.CATALOG.body(body).radius(), offset));
    }

    @Test
    void anInclinedAndAnOffsetRendezvous() {
        rendezvous(orbits(BodyCatalog.EARTH, Fixtures.LARGE, 15000, 6.9e6, 0, 1.1, 8,
                new Vector3(-200, 50, 30), 1));
    }

    @Test
    void anEccentricRendezvous() {
        rendezvous(orbits(BodyCatalog.EARTH, Fixtures.LARGE, 15000, 6.8e6, 0.3, 1.5, 0,
                Vector3.ZERO, 2));
    }

    @Test
    void aLunarRendezvous() {
        rendezvous(orbits(BodyCatalog.MOON, Fixtures.SMALL, 200, 1.85e6, 0.02, 1.05, 1,
                Vector3.ZERO, 3));
    }

    @Test
    void aHeliocentricRendezvous() {
        rendezvous(orbits(BodyCatalog.SUN, new Propulsion(5000, 200000, 30000), 15000,
                1.496e11, 0.02, 1.524, 1.8, new Vector3(1000, 0, 0), 4));
    }

    private static void hohmann(double radius, Propulsion engine, double propellant) {
        hohmann(Fixtures.craft(BodyCatalog.EARTH, engine,
                Fixtures.orbit(Fixtures.EARTH, 6.771e6, 0, 51.6, 10, 0, 0), propellant),
                600_000_000L, radius);
    }

    private static Transfer hohmann(Craft craft, long departure, double radius) {
        Transfer t = new TransferPlanner(Fixtures.CATALOG).hohmann(craft, departure, radius)
                .orElseThrow();
        // The circular orbit through the arrival point.
        StateVector before = Fixtures.coast(craft.body(), 0, craft.state().state(), departure);
        Vector3 v1 = before.velocity().plus(t.nodes().get(0).inertial(before));
        StateVector there = Fixtures.coast(craft.body(), departure,
                new StateVector(before.position(), v1), t.arrival());
        Vector3 h = there.position().cross(there.velocity());
        Vector3 circular = h.cross(there.position()).scale(
                Math.sqrt(Fixtures.EARTH / radius) / (h.norm() * there.position().norm()));
        assertTrue(arrives(craft, t, new StateVector(there.position(), circular)));
        return t;
    }

    @Test
    void hohmannH1AndH2() {
        hohmann(6791000, Fixtures.SMALL, 200);
        hohmann(42164000, Fixtures.LARGE, 15000);
    }

    /** From an ellipse to almost an apsis one of the two nodes is tiny, and R9 holds still. */
    @Test
    void hohmannWithATinyNode() {
        // Periapsis 7,000 km, apoapsis 8,000 km, leaving at periapsis, at every other orbit.
        StateVector state = Fixtures.orbit(Fixtures.EARTH, 7.5e6, 1.0 / 15, 30, 10, 0, 0);
        Craft craft = Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL, state, 200);
        long period = Math.round(Rendezvous.period(Fixtures.EARTH, state) * 1e6);

        Transfer departing = hohmann(craft, period, 8_000_003);
        double first = departing.nodes().get(0).deltaV().norm();
        assertTrue(first >= 1e-9 && first < 0.001, "departure " + first);

        Transfer arriving = hohmann(craft, period, 7_000_003);
        double second = arriving.nodes().get(1).deltaV().norm();
        assertTrue(second >= 1e-9 && second < 0.001, "arrival " + second);
    }
}
