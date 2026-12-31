package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** R8: the spec's windows cases and cheapness on random requests. */
class RendezvousTest {
    @Test
    void w1CostsAboutAHohmannTransfer() {
        DepartureWindows windows = Rendezvous.search(Rendezvous.w1());
        Rendezvous.check(Rendezvous.w1(), windows);
        double best = windows.best().orElseThrow().totalDeltaV();
        System.out.println("W1 best " + best);
        assertTrue(best <= 11.3065 * 1.01 + 1);
    }

    @Test
    void w2EveryPartCostsAboutAHohmannTransfer() {
        DepartureWindows windows = Rendezvous.search(Rendezvous.w2());
        Rendezvous.check(Rendezvous.w2(), windows);
        for (DepartureWindows.Part part : windows.parts()) {
            double cost = part.cheapest().orElseThrow().totalDeltaV();
            System.out.println("W2 part " + cost);
            assertTrue(cost <= 3856.6888 * 1.05 + 1);
        }
        assertTrue(windows.best().orElseThrow().totalDeltaV() <= 3856.6888 * 1.01 + 1);
    }

    @Test
    void w3GoesRoundSeveralTimes() {
        DepartureWindows windows = Rendezvous.search(Rendezvous.w3());
        Rendezvous.check(Rendezvous.w3(), windows);
        Transfer best = windows.best().orElseThrow();
        System.out.println("W3 best " + best.totalDeltaV() + " turns " + best.revolutions());
        assertTrue(best.totalDeltaV() <= 10.17 * 1.01 + 1);
        assertTrue(best.revolutions() > 1);
    }

    /** A request in the search range, small enough for the reference grid. */
    static Rendezvous.Case draw(Random random, double mostPeriods) {
        String body = Fixtures.BODIES[random.nextInt(3)];
        double mu = Fixtures.mu(body);
        double floor = 1.02 * Fixtures.CATALOG.body(body).radius();
        boolean elongated = random.nextBoolean();
        double highest = body.equals(Fixtures.BODIES[2]) ? 20 : 4;
        double[] a = new double[2];
        double[] e = new double[2];
        for (int i = 0; i < 2; i++) {
            e[i] = random.nextDouble() * (elongated ? 0.75 : 0.1);
            a[i] = floor * Fixtures.logUniform(random, 1.03, highest) / (1 - e[i]);
        }
        boolean coplanar = random.nextBoolean();
        double inclination = 180 * random.nextDouble();
        StateVector[] states = new StateVector[2];
        for (int i = 0; i < 2; i++) {
            states[i] = Fixtures.orbit(mu, a[i], e[i],
                    coplanar ? inclination : inclination + 20 * random.nextDouble(), 30,
                    360 * random.nextDouble(), 360 * random.nextDouble());
        }
        double shorter = 2 * Math.PI * Math.sqrt(Math.min(a[0], a[1]) / mu)
                * Math.min(a[0], a[1]);
        double flight = shorter * Fixtures.logUniform(random, 0.5, mostPeriods);
        double span = shorter * Fixtures.logUniform(random, 0.3, mostPeriods);
        int parts = 1 + random.nextInt((int) Math.max(1, Math.min(4, span / shorter / 0.1)));
        Vector3 offset = random.nextBoolean() ? Vector3.ZERO
                : Fixtures.direction(random).scale(500);
        return new Rendezvous.Case(Fixtures.craft(body, Fixtures.SMALL, states[0], 200),
                Rendezvous.coasting(body, states[1]),
                new RendezvousRequest(0, (long) (span * 1e6), parts, (long) (flight * 1e6),
                        floor, offset));
    }

    private static void cheapness(int cases, double mostPeriods, long seed) {
        double worst = 0;
        double worstBest = 0;
        for (int i = 0; i < cases; i++) {
            Rendezvous.Case c = draw(new Random(seed * 1_000_003 + i), mostPeriods);
            DepartureWindows windows = Rendezvous.search(c);
            Rendezvous.check(c, windows);
            double[] excess = Rendezvous.excess(c, windows);
            if (excess[0] > 0.02 || excess[1] > 0.005) {
                System.out.println("case " + i + " excess " + excess[0] + " " + excess[1]);
            }
            worst = Math.max(worst, excess[0]);
            worstBest = Math.max(worstBest, excess[1]);
        }
        System.out.printf("cheapness: %d requests, greatest excess of a part %.2f %%, of the best "
                + "%.2f %%%n", cases, 100 * worst, 100 * worstBest);
        assertTrue(worst <= 0.05);
        assertTrue(worstBest <= 0.01);
    }

    @Test
    void theCheapestAreAtMostAsDearAsAFinerGrid() {
        cheapness(30, 2.5, 1);
    }

    @Test
    @Tag("slow")
    void theCheapestAreAtMostAsDearAsAFinerGridOverManyRequests() {
        cheapness(600, 4, 2);
    }

    /** A distant, slow path and a low, fast one, one the craft's and one the target's. */
    private static Rendezvous.Case farAndNear(Random random, boolean craftFar, double periods) {
        double mu = Fixtures.EARTH;
        double far = Fixtures.logUniform(random, 2.5e7, 1e8);
        double near = Fixtures.logUniform(random, 6.7e6, 8e6);
        double inclination = 30 * random.nextDouble();
        StateVector[] states = new StateVector[2];
        for (int i = 0; i < 2; i++) {
            states[i] = Fixtures.orbit(mu, i == 0 == craftFar ? far : near,
                    i == 0 == craftFar ? 0.6 * random.nextDouble() : 0.01, inclination,
                    10 * random.nextDouble(), 360 * random.nextDouble(),
                    360 * random.nextDouble());
        }
        double shorter = 2 * Math.PI * Math.sqrt(near / mu) * near;
        return new Rendezvous.Case(
                Fixtures.craft(Fixtures.BODIES[0], Fixtures.SMALL, states[0], 200),
                Rendezvous.coasting(Fixtures.BODIES[0], states[1]),
                new RendezvousRequest(0, (long) (periods * shorter * 1e6), 2,
                        (long) (periods * shorter * 1e6), Rendezvous.FLOOR, Vector3.ZERO));
    }

    private static void within(Rendezvous.Case c) {
        DepartureWindows windows = Rendezvous.search(c);
        Rendezvous.check(c, windows);
        double[] excess = Rendezvous.excess(c, windows);
        assertTrue(excess[0] <= 0.05 && excess[1] <= 0.01,
                () -> excess[0] + " " + excess[1] + " " + c);
    }

    @Test
    void aDistantSlowPathAndALowFastOne() {
        for (int i = 0; i < 6; i++) {
            within(farAndNear(new Random(40 + i), i % 2 == 0, 6));
        }
    }

    @Test
    @Tag("slow")
    void aDistantSlowPathAndALowFastOneOverManyRequests() {
        for (int i = 0; i < 100; i++) {
            within(farAndNear(new Random(400 + i), i % 2 == 0, 8));
        }
    }

    @Test
    @Tag("slow")
    void flightsAndDeparturesOfThirtyFourPeriods() {
        for (int i = 0; i < 6; i++) {
            Random random = new Random(70 + i);
            Rendezvous.Case c = i < 2 ? farAndNear(random, i == 0, 34) : null;
            if (c == null) {
                Rendezvous.Case drawn = draw(random, 4);
                long period = (long) (Rendezvous.shorterPeriod(drawn) * 1e6);
                c = new Rendezvous.Case(drawn.craft(), drawn.target(), new RendezvousRequest(0,
                        34 * period, 8, 34 * period, drawn.request().lowestDistance(),
                        drawn.request().offset()));
            }
            within(c);
        }
    }

    /** A target that offers only what the search may use, and changes as told. */
    private record Target(Trajectory path, long from, long until, long elsewhere)
            implements Trajectory {
        @Override
        public long start() {
            throw new AssertionError("only segment and at may be used");
        }

        @Override
        public Segment segment(long t) {
            return path.segment(t);
        }

        @Override
        public TrajectoryResult at(long t) {
            if (t < from) {
                throw new IllegalArgumentException("not started");
            }
            if (t >= until) {
                return new TrajectoryResult.Failure("gone");
            }
            TrajectoryResult.Success s = (TrajectoryResult.Success) path.at(t);
            if (t < elsewhere) {
                return s;
            }
            AstroState there = new AstroState(BodyCatalog.MOON, t, s.state().state());
            return new TrajectoryResult.Success(there, s.propellant(), s.accuracyGuaranteed());
        }

        @Override
        public Optional<Bound> bound(long a, long b) {
            return Optional.empty();
        }
    }

    private static Rendezvous.Case with(Rendezvous.Case c, Trajectory target) {
        return new Rendezvous.Case(c.craft(), target, c.request());
    }

    @Test
    void theTargetIsReadOnlyThroughSegmentAndAt() {
        Rendezvous.Case c = Rendezvous.w1();
        assertEquals(Rendezvous.search(c), Rendezvous.search(with(c,
                new Target(c.target(), 0, Long.MAX_VALUE, Long.MAX_VALUE))));
    }

    @Test
    void aTargetThatStartsLateFailsOrLeavesForAnotherBody() {
        Rendezvous.Case c = Rendezvous.w1();
        long ten = 10 * Rendezvous.HOUR;
        Trajectory[] targets = {
            new Target(c.target(), ten, Long.MAX_VALUE, Long.MAX_VALUE),
            new Target(c.target(), 0, ten, Long.MAX_VALUE),
            new Target(c.target(), 0, Long.MAX_VALUE, ten)};
        for (int i = 0; i < targets.length; i++) {
            DepartureWindows windows = Rendezvous.search(with(c, targets[i]));
            int found = 0;
            for (DepartureWindows.Part part : windows.parts()) {
                if (part.cheapest().isEmpty()) {
                    continue;
                }
                found++;
                Transfer t = part.cheapest().get();
                assertTrue(i == 0 ? t.arrival() >= ten : t.arrival() < ten, t::toString);
                // R8's items, against the coast that the target is while it is there.
                Rendezvous.check(c, new DepartureWindows(windows.body(), windows.parts()));
            }
            // Three hours of flight at most: the parts that can reach the hours it is there.
            assertEquals(i == 0 ? 6 : 4, found, "target " + i);
        }
    }

    @Test
    void aTargetAboutAnotherBodyThroughoutGivesPartsWithoutTransfers() {
        Rendezvous.Case c = Rendezvous.w1();
        DepartureWindows windows = Rendezvous.search(with(c,
                new Target(c.target(), 0, Long.MAX_VALUE, 0)));
        assertEquals(8, windows.parts().size());
        assertTrue(windows.best().isEmpty());
    }

    @Test
    void aTargetThatBurns() {
        Rendezvous.Case c = Rendezvous.w1();
        Craft other = Fixtures.craft(BodyCatalog.EARTH, Fixtures.LARGE,
                Rendezvous.circle(6.791e6, 10), 15000);
        PlanResult planned = new ManoeuvrePlanner(Fixtures.CATALOG).plan(other, List.of(
                new ManoeuvreNode(6 * Rendezvous.HOUR, new Vector3(150, 40, 0))));
        Rendezvous.Case burning =
                with(c, ((PlanResult.Success) planned).plan().trajectory());
        DepartureWindows windows = Rendezvous.search(burning);
        Rendezvous.check(burning, windows);
        double[] excess = Rendezvous.excess(burning, windows);
        assertTrue(excess[0] <= 0.05 && excess[1] <= 0.01, excess[0] + " " + excess[1]);
    }

    @Test
    void outsideTheSearchRangeTheCallEnds() {
        Rendezvous.Case c = Rendezvous.w1();
        long hour = Rendezvous.HOUR;
        RendezvousRequest[] requests = {
            new RendezvousRequest(0, 1000, 1000, 1, Rendezvous.FLOOR, Vector3.ZERO),
            new RendezvousRequest(0, 24 * hour, 1000, 3 * hour, Rendezvous.FLOOR, Vector3.ZERO),
            new RendezvousRequest(0, hour, 1, 1, Rendezvous.FLOOR, Vector3.ZERO),
            new RendezvousRequest(0, hour, 1, hour, 1e12, Vector3.ZERO),
            new RendezvousRequest(0, hour, 1, hour, 0, new Vector3(1e300, -1e300, 1e300))};
        for (RendezvousRequest request : requests) {
            DepartureWindows windows =
                    Rendezvous.search(new Rendezvous.Case(c.craft(), c.target(), request));
            assertEquals(request.parts(), windows.parts().size());
        }
    }

    /**
     * Verification report R001, F4: flights of a microsecond returned transfers at 10¹¹ to
     * 10¹³ m/s, where the rounding of a velocity to a double alone breaks item 4's limit of
     * 1e-4 m/s. No transfer is the only answer that keeps items 1 to 5.
     */
    @Test
    void flightsOfAMicrosecondReturnNoTransfer() {
        Trajectory burning = new PoweredTrajectory(Fixtures.CATALOG, BodyCatalog.EARTH,
                Fixtures.SMALL, new FlightState(0, Rendezvous.circle(6.791e6, 9), 200),
                List.of(new Burn(500_000_000L, 1_100_000_000L, 0.02, new Vector3(1, 0, 0),
                        new Vector3(0, 0, 1e-3))), false);
        Trajectory coasting = new KeplerCoast(Fixtures.CATALOG, new AstroState(BodyCatalog.EARTH,
                0, Rendezvous.circle(6.791e6, 10)), false);
        StateVector[] starts = {
            new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 12_000, 0)),
            new StateVector(new Vector3(2_000, 0, 0), new Vector3(0, 446430.5295939112, 0))};
        for (StateVector start : starts) {
            for (Trajectory target : new Trajectory[] {burning, coasting}) {
                Rendezvous.Case c = new Rendezvous.Case(
                        Fixtures.craft(BodyCatalog.EARTH, Fixtures.SMALL, start, 200), target,
                        new RendezvousRequest(0, 1L << 61, 1, 1, 0, Vector3.ZERO));
                DepartureWindows windows = Rendezvous.search(c);
                assertEquals(Optional.empty(), windows.best(), () -> windows.toString());
            }
        }
    }

    @Test
    void argumentsThatAreNotAllowed() {
        Rendezvous.Case c = Rendezvous.w1();
        TransferPlanner planner = new TransferPlanner(Fixtures.CATALOG);
        assertThrows(NullPointerException.class,
                () -> planner.rendezvous(null, c.target(), c.request()));
        assertThrows(NullPointerException.class,
                () -> planner.rendezvous(c.craft(), null, c.request()));
        assertThrows(NullPointerException.class,
                () -> planner.rendezvous(c.craft(), c.target(), null));
        Craft later = new Craft(BodyCatalog.EARTH, Fixtures.SMALL,
                new FlightState(5, c.craft().state().state(), 200));
        assertThrows(IllegalArgumentException.class,
                () -> planner.rendezvous(later, c.target(), c.request()));
        Craft unknown =
                new Craft("spacemod:pluto", Fixtures.SMALL, c.craft().state());
        assertThrows(IllegalArgumentException.class,
                () -> planner.rendezvous(unknown, c.target(), c.request()));
        Object[][] bad = {
            {10L, 10L, 1, 1L, 0.0}, {0L, 10L, 0, 1L, 0.0}, {0L, 5000L, 1001, 1L, 0.0},
            {0L, 10L, 11, 1L, 0.0}, {0L, 10L, 1, 0L, 0.0},
            {0L, 10L, 1, Long.MAX_VALUE - 9, 0.0}, {0L, 10L, 1, 1L, -1.0},
            {0L, 10L, 1, 1L, Double.NaN}};
        for (Object[] b : bad) {
            assertThrows(IllegalArgumentException.class, () -> new RendezvousRequest((long) b[0],
                    (long) b[1], (int) b[2], (long) b[3], (double) b[4], Vector3.ZERO));
        }
        assertThrows(IllegalArgumentException.class, () -> new RendezvousRequest(0, 10, 1, 1, 0,
                new Vector3(Double.NaN, 0, 0)));
        assertThrows(NullPointerException.class,
                () -> new RendezvousRequest(0, 10, 1, 1, 0, null));
    }

    @Test
    void theSameArgumentsGiveTheSameWindows() {
        assertEquals(Rendezvous.search(Rendezvous.w1()), Rendezvous.search(Rendezvous.w1()));
    }
}
