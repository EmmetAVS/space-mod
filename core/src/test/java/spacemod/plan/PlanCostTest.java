package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R10's ceilings, on the machine that runs the test. */
class PlanCostTest {
    private static final ManoeuvrePlanner PLANNER = new ManoeuvrePlanner(Fixtures.CATALOG);

    private static double seconds(Runnable work) {
        long started = System.nanoTime();
        work.run();
        return (System.nanoTime() - started) / 1e9;
    }

    @Test
    void aNodeAtTheLimitsOfTheRange() {
        StateVector low = Fixtures.orbit(Fixtures.EARTH, 6.6e6, 0, 30, 0, 0, 0);
        Craft craft = Fixtures.craft(BodyCatalog.EARTH, new Propulsion(1000, 3000, 3000), low,
                2000);
        // Half a radian at a low thrust, and forty periods later another.
        double period = Rendezvous.period(Fixtures.EARTH, low);
        List<ManoeuvreNode> nodes = List.of(
                new ManoeuvreNode(1_000_000_000L, new Vector3(400, 30, 20)),
                new ManoeuvreNode((long) (39 * period * 1e6), new Vector3(-200, 0, 0)));
        PLANNER.plan(craft, nodes); // warm
        double taken = seconds(() -> assertTrue(
                PLANNER.plan(craft, nodes) instanceof PlanResult.Success));
        System.out.printf("cost: two nodes in range %.3f s%n", taken);
        assertTrue(taken <= 2);
    }

    @Test
    void aNodeFarOutsideTheRange() {
        double worst = 0;
        for (double radius : new double[] {100, 5e5, 6.8e6}) {
            for (double duration : new double[] {30, 5000, 20000}) {
                StateVector state = Fixtures.orbit(Fixtures.EARTH, radius, 0, 10, 20, 30, 0);
                Craft craft = Fixtures.craft(BodyCatalog.EARTH,
                        new Propulsion(1000, 1_001_000.0 * 20000 / duration, 20000), state, 1e6);
                List<ManoeuvreNode> nodes = List.of(new ManoeuvreNode(10_000_000_000L,
                        new Vector3(20000, 3000, -2000)));
                worst = Math.max(worst, seconds(() -> PLANNER.plan(craft, nodes)));
            }
        }
        System.out.printf("cost: worst node outside the range %.3f s%n", worst);
        assertTrue(worst <= 30);
    }

    /** A tiny node beside one with no burn has the plan attempted twice (R2). */
    @Test
    void aTinyNodeBesideANodeFarOutsideTheRange() {
        StateVector state = Fixtures.orbit(Fixtures.EARTH, 6.8e6, 0, 10, 20, 30, 0);
        Craft craft = Fixtures.craft(BodyCatalog.EARTH,
                new Propulsion(1000, 1_001_000.0 * 20000 / 20000, 20000), state, 1e6);
        List<ManoeuvreNode> nodes = List.of(
                new ManoeuvreNode(1_000_000_000L, new Vector3(1e-6, 0, 0)),
                new ManoeuvreNode(10_000_000_000L, new Vector3(20000, 3000, -2000)));
        double taken = seconds(() -> PLANNER.plan(craft, nodes));
        System.out.printf("cost: tiny node and a node outside the range %.3f s%n", taken);
        assertTrue(taken <= 30);
    }

    @Test
    void theReferenceWindows() {
        for (Rendezvous.Case c : List.of(Rendezvous.w1(), Rendezvous.w2(), Rendezvous.w3())) {
            Rendezvous.search(c); // warm
            double taken = seconds(() -> Rendezvous.search(c));
            System.out.printf("cost: reference windows %.3f s%n", taken);
            assertTrue(taken <= 2);
        }
    }

    /** The far corner of the search range: 34 periods of each, elongated orbits. */
    @Test
    @Tag("slow")
    void theDearestRequestsInTheSearchRange() {
        double mu = Fixtures.EARTH;
        double a = 1.02 * Rendezvous.FLOOR / 0.25;
        StateVector craft = Fixtures.orbit(mu, a, 0.75, 30, 0, 0, 180);
        StateVector target = Fixtures.orbit(mu, a * 1.02, 0.75, 35, 0, 40, 170);
        long period = (long) (2 * Math.PI * Math.sqrt(a * a * a / mu) * 1e6);
        for (int parts : new int[] {1, 8, 340}) {
            Rendezvous.Case c = new Rendezvous.Case(
                    Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL, craft, 200),
                    Rendezvous.coasting(BodyCatalog.EARTH, target),
                    new RendezvousRequest(0, 34 * period, parts, 34 * period, Rendezvous.FLOOR,
                            Vector3.ZERO));
            double taken = seconds(() -> Rendezvous.search(c));
            System.out.printf("cost: 34 by 34 periods in %d parts %.1f s%n", parts, taken);
            assertTrue(taken <= 120);
        }
    }

    @Test
    @Tag("slow")
    void requestsFarOutsideTheSearchRangeEnd() {
        Rendezvous.Case c = Rendezvous.w1();
        long hour = Rendezvous.HOUR;
        long ages = Long.MAX_VALUE / 2;
        RendezvousRequest[] requests = {
            new RendezvousRequest(0, 1000 * hour, 1, 1000 * hour, 0, Vector3.ZERO),
            new RendezvousRequest(0, ages, 3, ages, Rendezvous.FLOOR, Vector3.ZERO),
            new RendezvousRequest(0, ages, 1000, ages, 0, Vector3.ZERO)};
        for (RendezvousRequest request : requests) {
            double taken = seconds(() -> Rendezvous.search(
                    new Rendezvous.Case(c.craft(), c.target(), request)));
            System.out.printf("cost: outside the range %.1f s for %s%n", taken, request);
            assertTrue(taken <= 240);
        }
    }
}
