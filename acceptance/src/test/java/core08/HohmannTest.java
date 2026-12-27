package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.Transfer;
import spacemod.plan.TransferPlanner;

/** Acceptance criterion 5: R7. */
class HohmannTest {
    static final TransferPlanner PLANNER = new TransferPlanner(T.CATALOG);

    static Craft circular(double r, double propellant, spacemod.flight.Propulsion e) {
        return new Craft(T.EARTH, e, T.flight(0, T.state(r, 0, 0, 0, Math.sqrt(T.mu(T.EARTH) / r), 0), propellant));
    }

    @Test
    void referenceCases() {
        T.Failures bad = new T.Failures();
        double[][] cases = {{6791000, 5.655340, 5.651171, 2778.571679}, {42164000, 2399.467840, 1457.221004, 19044.316206}};
        for (double[] c : cases) {
            Craft craft = circular(6771000, 200, T.SMALL);
            Transfer x = PLANNER.hohmann(craft, 1234 * T.S, c[0]).orElseThrow();
            check(craft, 1234 * T.S, c[0], x, bad);
            assertEquals(c[1], x.nodes().get(0).deltaV().norm(), 1e-4);
            assertEquals(c[2], x.nodes().get(1).deltaV().norm(), 1e-4);
            assertEquals(c[1] + c[2], x.totalDeltaV(), 1e-4);
            assertEquals(c[3], (x.arrival() - x.departure()) / 1e6, 1.6e-6);
            // Raising a circular orbit is all prograde.
            assertTrue(x.nodes().get(0).deltaV().x() > 5 && x.nodes().get(1).deltaV().x() > 5, x.toString());
        }
        bad.check("H1 and H2");
    }

    /** R7 in exact arithmetic. Returns the arrival state after both nodes. */
    static Orbit.State check(Craft craft, long departure, double radius, Transfer x, T.Failures bad) {
        String text = x + "\n    to " + radius + " m of " + craft;
        double mu = T.mu(craft.body());
        bad.require(x.body().equals(craft.body()) && x.revolutions() == 0 && x.departure() == departure
            && x.nodes().size() == 2, () -> "R7: " + text);
        if (x.nodes().size() != 2) {
            return null;
        }
        ManoeuvreNode one = x.nodes().get(0);
        ManoeuvreNode two = x.nodes().get(1);
        bad.require(one.time() == departure && two.time() == x.arrival(), () -> "R7: node times: " + text);
        Orbit orbit = new Orbit(craft.state().state(), mu);
        Big since = Ideal.elapsed(craft.state().time(), departure);
        Orbit.State before = since.signum() == 0 ? orbit.start() : orbit.after(since);
        Big[] left = Orbit.plus(before.v(), Ideal.turned(Ideal.axes(before), one.deltaV()));
        Big r1 = before.distance();
        Big a = r1.add(Big.of(radius)).shift(-1);
        Big bmu = Big.of(mu);
        horizontal(orbit, before.r(), left, bmu.mul(Big.TWO.div(r1).sub(Big.ONE.div(a))).sqrt(), "first", bad, text);
        double flight = Big.PI.mul(a.mul(a).mul(a).div(bmu).sqrt()).mul(1_000_000).value();
        double off = Math.abs(Ideal.elapsed(departure, x.arrival()).mul(1_000_000).value() - flight);
        bad.require(off <= 0.5 + 1e-3 + 4e-15 * flight, () -> "R7: arrives " + off + " us from half a period: " + text);
        Orbit.State met = new Orbit(new Orbit.State(before.r(), left), mu).after(Ideal.elapsed(departure, x.arrival()));
        Big[] there = Orbit.plus(met.v(), Ideal.turned(Ideal.axes(met), two.deltaV()));
        double apart = Math.abs(met.distance().sub(Big.of(radius)).value());
        bad.require(apart <= 0.1 + 1e-8 * radius, () -> "R7: arrives " + apart + " m from the radius: " + text);
        horizontal(orbit, met.r(), there, bmu.div(Big.of(radius)).sqrt(), "second", bad, text);
        double sum = one.deltaV().norm() + two.deltaV().norm();
        bad.require(Math.abs(x.totalDeltaV() - sum) <= 1e-12 * sum, () -> "R7: the nodes add up to " + sum + ": " + text);
        return new Orbit.State(met.r(), there);
    }

    /** Whether {@code v} is horizontal at {@code r}, in the direction of motion, with this speed: to 1e-4 m/s. */
    private static void horizontal(Orbit orbit, Big[] r, Big[] v, Big speed, String node, T.Failures bad, String text) {
        Big[] along = Orbit.cross(orbit.h, r);
        Big[] due = Orbit.times(along, speed.div(Orbit.norm(along)));
        double off = Transfers.apart(due, v);
        bad.require(off <= 1e-4, () -> "R7: after the " + node + " node the velocity is " + off + " m/s off: " + text);
    }

    @Test
    void fromAnyOrbitInwardAndOutward() {
        T.Failures bad = new T.Failures();
        T.parallel(T.count(6000), i -> {
            Random g = T.rng("hohmann", i);
            String body = T.BODIES[i % 3];
            double mu = T.mu(body);
            double low = Draw.lowest(mu);
            double r = T.log(g, body.equals(T.SUN) ? 1e10 : low, Math.min(1e12, 1e5 * low));
            double circular = Math.sqrt(mu / r);
            boolean round = g.nextInt(3) == 0;
            Vector3 up = T.randomUnit(g);
            Vector3 across = T.randomAcross(g, up);
            Vector3 v = round ? across.scale(circular) : across.plus(up.scale(g.nextGaussian()))
                .scale(circular * (0.5 + 0.7 * g.nextDouble()));
            long t0 = (long) T.log(g, 1, 1e15);
            Craft craft = new Craft(body, T.SMALL, T.flight(t0, new StateVector(up.scale(r), v), 100));
            long departure = t0 + (g.nextInt(5) == 0 ? 0 : (long) (Orbit.timeScale(r, mu) * 1e6 * 60 * g.nextDouble()));
            Orbit orbit = new Orbit(craft.state().state(), mu);
            if (orbit.supported(1e-6) != 1 || orbit.tooClose(1) != null) {
                return;
            }
            double now = (departure == t0 ? orbit.start() : orbit.after(Ideal.elapsed(t0, departure))).distance().value();
            double ratio = g.nextInt(6) == 0 ? 1 + 1e-6 * g.nextGaussian() : T.log(g, 0.02, 50);
            double radius = Math.min(1e13, now * ratio);
            double flight = Math.PI * Orbit.timeScale((now + radius) / 2, mu) * 1e6;
            if (departure + flight > 9e18) {
                return;                             // no instant can hold the arrival
            }
            Optional<Transfer> x = PLANNER.hohmann(craft, departure, radius);
            if (x.isEmpty()) {
                bad.add("R7: empty, from " + now + " to " + radius + " m of " + craft);
                return;
            }
            check(craft, departure, radius, x.get(), bad);
            if (round) {
                double a = (r + radius) / 2;
                double closed = Math.abs(Math.sqrt(mu * (2 / r - 1 / a)) - circular)
                    + Math.abs(Math.sqrt(mu / radius) - Math.sqrt(mu * (2 / radius - 1 / a)));
                bad.require(Math.abs(x.get().totalDeltaV() - closed) <= 1e-4, () -> "R7: costs " + x.get().totalDeltaV()
                    + ", closed form " + closed + ": to " + radius + " m of " + craft);
            }
        });
        bad.check("Hohmann transfers");
    }

    @Test
    void emptyWithoutAStateOrAPlane() {
        Craft falling = new Craft(T.EARTH, T.SMALL, T.flight(0, T.state(7e6, 0, 0, -100, 0, 0), 200));
        Craft still = new Craft(T.EARTH, T.SMALL, T.flight(0, T.state(7e6, 0, 0, 0, 0, 0), 200));
        Craft plunging = new Craft(T.EARTH, T.SMALL, T.flight(0, T.state(7e6, 0, 0, -1000, 1e-3, 0), 200));
        for (Craft c : List.of(falling, still)) {
            assertEquals(Optional.empty(), PLANNER.hohmann(c, 0, 8e6));
            assertEquals(Optional.empty(), PLANNER.hohmann(c, T.HOUR, 8e6));
        }
        assertTrue(PLANNER.hohmann(plunging, 0, 8e6).isPresent());
        assertEquals(Optional.empty(), PLANNER.hohmann(plunging, T.HOUR, 8e6));
    }

    /** R11: a result, never an exception. */
    @Test
    void anyNumbersAtAll() {
        T.Failures bad = new T.Failures();
        Craft c = circular(7e6, 100, T.SMALL);
        for (double radius : new double[] {Double.MIN_VALUE, 1e-300, 1e-6, 1, 7e6, 1e13, 1e20, 1e100, 1e300, Double.MAX_VALUE}) {
            for (long t : new long[] {0, 1, T.DAY, 1L << 62, Long.MAX_VALUE}) {
                try {
                    PLANNER.hohmann(c, t, radius).ifPresent(x -> bad.require(x.body().equals(T.EARTH)
                        && x.departure() == t && x.arrival() >= t, x::toString));
                } catch (RuntimeException e) {
                    bad.add("R11: hohmann(" + t + ", " + radius + ") threw " + e);
                }
            }
        }
        bad.check("Hohmann with wild numbers");
    }
}
