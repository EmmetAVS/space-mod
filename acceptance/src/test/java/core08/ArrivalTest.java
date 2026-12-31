package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvrePlan;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.trajectory.TrajectoryResult;

/** Acceptance criterion 7: R9. Transfers are planned as burns, and the craft must be where they aim. */
class ArrivalTest {
    /** Flies a transfer; {@code aim} is the state at its arrival that the craft should be coasting through. */
    private static void fly(Craft craft, Transfer x, Orbit.State aim, T.Failures bad, T.Worst worst) {
        String text = x + "\n    of " + craft;
        Ideal ideal = new Ideal(craft, x.nodes());
        String outside = Range.outside(craft, ideal);
        if (outside != null) {
            throw new IllegalStateException("suite defect: outside R4, " + outside + ": " + text);
        }
        ManoeuvrePlan plan = Plans.plan(craft, x.nodes(), true, bad, new Plans.Margins());
        if (plan == null) {
            bad.add("R9: no plan for " + text);
            return;
        }
        // A node left out leaves no burn at its end: then the craft must be where R9 says at the arrival.
        long end = plan.burns().size() == x.nodes().size() ? plan.burns().get(plan.burns().size() - 1).burn().end()
            : x.arrival();
        StateVector got = ((TrajectoryResult.Success) plan.trajectory().at(end)).state().state();
        Orbit.State due = new Orbit(aim, T.mu(craft.body())).after(Ideal.elapsed(x.arrival(), end));
        double dr = Transfers.apart(due.r(), got.position());
        double dv = Transfers.apart(due.v(), got.velocity());
        double lr = 0.3 + 1e-8 * due.distance().value();
        worst.add(Math.max(dr / lr, dv / 2e-4), () -> text);
        bad.require(dr <= lr && dv <= 2e-4, () -> "R9: " + dr + " m (limit " + lr + ") and " + dv
            + " m/s from the aim, with " + plan.burns().size() + " burns: " + text);
    }

    private static void rendezvous(Meet.Request r, T.Failures bad, T.Worst worst) {
        Transfer x = Meet.PLANNER.rendezvous(r.craft(), r.target(), r.q()).best().orElse(null);
        if (x == null) {
            bad.add("R8: no transfer for " + r);
            return;
        }
        Orbit.State aim = Transfers.aim(r.target(), r.craft().body(), x.arrival(), r.q().offset()).state();
        fly(r.craft(), x, aim, bad, worst);
        if (r.q().offset().equals(Vector3.ZERO)) {
            // The target itself, not only its coast from the arrival.
            ManoeuvrePlan plan = Plans.plan(r.craft(), x.nodes(), true, bad, new Plans.Margins());
            long end = plan == null ? 0 : plan.burns().get(plan.burns().size() - 1).burn().end();
            if (plan != null) {
                StateVector a = ((TrajectoryResult.Success) plan.trajectory().at(end)).state().state();
                StateVector b = ((TrajectoryResult.Success) r.target().at(end)).state().state();
                double dr = T.distance(a.position(), b.position());
                double dv = T.distance(a.velocity(), b.velocity());
                bad.require(dr <= 0.3 + 1e-8 * b.position().norm() + 0.01 && dv <= 2e-4 + 1e-5, () -> "R9: " + dr
                    + " m and " + dv + " m/s from the target: " + r);
            }
        }
    }

    @Test
    void windowsWithTheirEngines() {
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("arrival / limit");
        Meet.windows().forEach(r -> rendezvous(r, bad, worst));
        T.report("arrival-windows.txt", worst.toString());
        bad.check("W1 to W3 flown");
    }

    private static Propulsion engine(double exhaust, double thrust) {
        return new Propulsion(2000, thrust, exhaust);
    }

    /** An inclined and an eccentric rendezvous about the Earth, one about the Moon and one about the Sun. */
    @Test
    void chosenRendezvous() {
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("arrival / limit");
        double e = T.mu(T.EARTH);
        double vc = Math.sqrt(e / 7e6);
        for (Vector3 offset : List.of(Vector3.ZERO, T.v(-100, 0, 30))) {
            StateVector low = T.state(7e6, 0, 0, 0, vc, 0);
            Craft a = new Craft(T.EARTH, engine(4000, 100000), new FlightState(77, low, 6000));
            double k = Math.sqrt(e / 7.4e6);
            StateVector inclined = T.state(0, 7.4e6, 0, -k * Math.cos(0.1), 0, k * Math.sin(0.1));
            rendezvous(Meet.request("inclined", a, inclined, new RendezvousRequest(T.HOUR, 13 * T.HOUR, 4, 6 * T.HOUR,
                6.5e6, offset)), bad, worst);
            // Periapsis 7,000 km, eccentricity 0.6.
            StateVector eccentric = T.state(-7e6, 0, 0, 0, -vc * Math.sqrt(1.6), 0);
            rendezvous(Meet.request("eccentric", a, eccentric, new RendezvousRequest(T.HOUR, 25 * T.HOUR, 4,
                12 * T.HOUR, 6.5e6, offset)), bad, worst);
            double m = Math.sqrt(T.mu(T.MOON) / 1.84e6);
            Craft b = new Craft(T.MOON, engine(3000, 30000), new FlightState(0, T.state(1.84e6, 0, 0, 0, m, 0), 3000));
            double n = Math.sqrt(T.mu(T.MOON) / 2.2e6);
            rendezvous(Meet.request("lunar", b, T.state(0, -2.2e6, 0, n, 0, 0.02 * n), new RendezvousRequest(T.HOUR, 20 * T.HOUR, 3, 8 * T.HOUR,
                1.75e6, offset)), bad, worst);
            double s = Math.sqrt(T.mu(T.SUN) / 1.496e11);
            double q = Math.sqrt(T.mu(T.SUN) / 2.28e11);
            Craft c = new Craft(T.SUN, engine(9000, 20000), new FlightState(0, T.state(1.496e11, 0, 0, 0, s, 0), 6000));
            rendezvous(Meet.request("heliocentric", c, T.state(0, 2.28e11, 0, -q, 0, 0.02 * q), new RendezvousRequest(
                T.DAY, 800 * T.DAY, 4, 500 * T.DAY, 1e10, offset)), bad, worst);
        }
        T.report("arrival-chosen.txt", worst.toString());
        bad.check("chosen rendezvous flown");
    }

    /** Random transfers, with an engine that keeps their burns inside R4's range. */
    @Test
    void randomRendezvous() {
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("arrival / limit");
        AtomicInteger flown = new AtomicInteger();
        for (int i = 0; i < T.count(200); i++) {
            Random g = T.rng("fly", i);
            Meet.Request r;
            do {
                r = Meet.random(g, i, 6);
            } while (Meet.outside(r) != null);
            Transfer x = Meet.PLANNER.rendezvous(r.craft(), r.target(), r.q()).best().orElse(null);
            if (x == null) {
                continue;
            }
            double ve = Math.max(3000, 1.2 * x.totalDeltaV());
            Craft craft = new Craft(r.craft().body(), engine(ve, 200000), T.flight(r.craft().state().time(),
                r.craft().state().state(), 2000 * (1.3 * Math.exp(1.2 * x.totalDeltaV() / ve) - 1)));
            if (Range.outside(craft, new Ideal(craft, x.nodes())) != null) {
                continue;
            }
            flown.incrementAndGet();
            fly(craft, x, Transfers.aim(r.target(), craft.body(), x.arrival(), r.q().offset()).state(), bad, worst);
        }
        T.report("arrival-random.txt", flown + " flown\n" + worst);
        bad.check("random rendezvous flown");
        assertTrue(flown.get() >= T.count(200) / 4, "suite defect: only " + flown + " transfers could be flown");
    }

    /** A Hohmann transfer flown to the circular orbit through its arrival point. */
    private static void hohmann(Craft craft, long departure, double radius, T.Failures bad, T.Worst worst,
                                AtomicInteger[] sizes) {
        Transfer x = HohmannTest.PLANNER.hohmann(craft, departure, radius).orElse(null);
        if (x == null) {
            bad.add("R7: empty, to " + radius + " m of " + craft);
            return;
        }
        Orbit.State met = HohmannTest.check(craft, departure, radius, x, bad);
        if (met == null || Range.outside(craft, new Ideal(craft, x.nodes())) != null) {
            return;
        }
        for (int k = 0; k < 2; k++) {
            if (Ideal.tiny(x.nodes().get(k))) {
                sizes[k].incrementAndGet();
            }
        }
        Big[] along = Orbit.cross(new Orbit(craft.state().state(), T.mu(craft.body())).h, met.r());
        Big speed = Big.of(T.mu(craft.body())).div(met.distance()).sqrt();
        fly(craft, x, new Orbit.State(met.r(), Orbit.times(along, speed.div(Orbit.norm(along)))), bad, worst);
    }

    /**
     * R9 for Hohmann transfers with a node below 0.001 m/s, which R7 fixes: both nodes on a circular orbit
     * with a radius a few metres away, the first from an apsis of an ellipse to nearly the other one, and the
     * second from any point of an ellipse to nearly the present distance.
     */
    @Test
    void hohmannWithTinyNodes() {
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("arrival / limit");
        AtomicInteger[] sizes = {new AtomicInteger(), new AtomicInteger()};
        // From 6771000 m a metre of radius is 2.8e-4 m/s in each node.
        for (double more : new double[] {-3, -1.5, -0.75, 0.75, 1, 2, 3, 3.5}) {
            hohmann(HohmannTest.circular(6771000, 200, T.SMALL), T.HOUR, 6771000 + more, bad, worst, sizes);
        }
        T.parallel(T.count(600), i -> {
            Random g = T.rng("tiny hohmann", i);
            String body = T.BODIES[i % 3];
            double mu = T.mu(body);
            double r = body.equals(T.SUN) ? T.log(g, 2e10, 5e11) : T.log(g, 1.2 * Draw.lowest(mu), 20 * Draw.lowest(mu));
            double circular = Math.sqrt(mu / r);
            Vector3 up = T.randomUnit(g);
            Vector3 across = T.randomAcross(g, up);
            int kind = i % 3;
            double f = kind == 0 ? 1 : 1 + (g.nextBoolean() ? 1 : -1) * T.log(g, 1e-3, 0.1);
            Vector3 v = across.scale(f * circular);
            if (kind == 2) {
                v = v.plus(up.scale(0.1 * g.nextGaussian() * circular));
            }
            Craft craft = new Craft(body, new Propulsion(2000, T.log(g, 2000, 40000), 4000),
                T.flight(0, new StateVector(up.scale(r), v), 1500));
            Orbit orbit = new Orbit(craft.state().state(), mu);
            long departure = T.HOUR;
            double now = r;
            double radius;
            // A change of radius that moves a node by about this much.
            double metres = T.log(g, 1e-6, 0.999e-3) * 4 * r / circular;
            if (kind == 1) {
                // At the apsis where it starts, one period on: the other apsis is 2a - r away.
                departure = (long) Math.rint(1e6 * orbit.period.value());
                radius = 2 / orbit.alpha.value() - r;
            } else {
                now = orbit.after(Orbit.seconds(java.math.BigInteger.valueOf(departure))).distance().value();
                radius = now;
            }
            radius += g.nextBoolean() ? metres : -metres;
            hohmann(craft, departure, radius, bad, worst, sizes);
        });
        T.report("arrival-hohmann-tiny.txt", "tiny first nodes " + sizes[0] + ", tiny second nodes " + sizes[1] + "\n"
            + worst);
        bad.check("Hohmann transfers with tiny nodes");
        assertTrue(sizes[0].get() > T.count(600) / 8 && sizes[1].get() > T.count(600) / 8,
            "suite defect: tiny nodes " + sizes[0] + " and " + sizes[1]);
    }

    /** H1 and H2: after the last burn, the circular orbit through the arrival point. */
    @Test
    void hohmann() {
        T.Failures bad = new T.Failures();
        T.Worst worst = new T.Worst("arrival / limit");
        for (double radius : new double[] {6791000, 42164000}) {
            boolean far = radius > 1e7;
            Craft craft = HohmannTest.circular(6771000, far ? 15000 : 200, far ? T.LARGE : T.SMALL);
            Transfer x = HohmannTest.PLANNER.hohmann(craft, T.HOUR, radius).orElseThrow();
            Orbit.State met = HohmannTest.check(craft, T.HOUR, radius, x, bad);
            // The circular orbit through that point, in the plane of the craft's orbit.
            Big[] along = Orbit.cross(new Orbit(craft.state().state(), T.mu(T.EARTH)).h, met.r());
            Big speed = Big.of(T.mu(T.EARTH)).div(met.distance()).sqrt();
            assertEquals(radius, met.distance().value(), 1);
            fly(craft, x, new Orbit.State(met.r(), Orbit.times(along, speed.div(Orbit.norm(along)))), bad, worst);
        }
        T.report("arrival-hohmann.txt", worst.toString());
        bad.check("H1 and H2 flown");
    }
}
