package core08;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.DepartureWindows;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.plan.TransferPlanner;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Trajectory;

/** Rendezvous requests: those of the spec, random ones in R8's search range, and what must hold of any answer. */
final class Meet {
    static final TransferPlanner PLANNER = new TransferPlanner(T.CATALOG);
    /** The reference grid's steps in the shorter period: three times the 24 of the spec's own measure. */
    static final int FINENESS = 72;

    record Request(String name, Craft craft, Trajectory target, StateVector targetNow, RendezvousRequest q,
                   double shorter) {
        @Override
        public String toString() {
            return name + ": " + q + "\n    craft " + craft + "\n    target at the same instant " + targetNow;
        }
    }

    private Meet() {}

    static double period(StateVector s, double mu) {
        Orbit o = new Orbit(s, mu);
        return o.period == null ? Double.POSITIVE_INFINITY : o.period.value();
    }

    static StateVector circle(double r, double degrees) {
        double v = Math.sqrt(T.mu(T.EARTH) / r);
        double a = Math.toRadians(degrees);
        return T.state(r * Math.cos(a), r * Math.sin(a), 0, -v * Math.sin(a), v * Math.cos(a), 0);
    }

    static Request request(String name, Craft craft, StateVector target, RendezvousRequest q) {
        long t0 = craft.state().time();
        double mu = T.mu(craft.body());
        return new Request(name, craft, new KeplerCoast(T.CATALOG, T.astro(craft.body(), t0, target), false), target, q,
            Math.min(period(craft.state().state(), mu), period(target, mu)));
    }

    /** W1 to W3 of the spec: the craft's state is ten minutes before the first departure, to leave time to burn. */
    static List<Request> windows() {
        List<Request> all = new ArrayList<>();
        double[][] w = {{6791000, 10, 24, 8, 3}, {42164000, 0, 24, 8, 12}, {6771000, 5, 6, 4, 12}};
        for (int i = 0; i < 3; i++) {
            boolean large = i == 1;
            Craft craft = new Craft(T.EARTH, large ? T.LARGE : T.SMALL, new FlightState(0, circle(6771000, 0),
                large ? T.LARGE_PROPELLANT : T.SMALL_PROPELLANT));
            long first = 600 * T.S;
            all.add(request("W" + (i + 1), craft, circle(w[i][0], w[i][1]), new RendezvousRequest(first,
                first + (long) w[i][2] * T.HOUR, (int) w[i][3], (long) w[i][4] * T.HOUR, 6471008.8, Vector3.ZERO)));
        }
        return all;
    }

    /** An orbit of a given semi-major axis whose periapsis stays above {@code low}. */
    private static StateVector orbit(Random g, double mu, double a, double most, double low, Vector3 normal) {
        double e = Math.min(g.nextInt(3) == 0 ? 0 : g.nextInt(4) == 0 ? most : most * g.nextDouble(), 1 - low / a);
        Vector3 x = T.randomAcross(g, normal);
        Vector3 y = normal.cross(x);
        double p = a * (1 - e * e);
        double k = Math.sqrt(mu / p);
        double f = 2 * Math.PI * g.nextDouble();
        double r = p / (1 + e * Math.cos(f));
        return new StateVector(x.scale(r * Math.cos(f)).plus(y.scale(r * Math.sin(f))),
            x.scale(-k * Math.sin(f)).plus(y.scale(k * (e + Math.cos(f)))));
    }

    /** A request inside R8's search range; {@code most} limits its flights and departures, in periods. */
    static Request random(Random g, int kind, double most) {
        String body = T.BODIES[kind % 3];
        double mu = T.mu(body);
        double low = g.nextInt(5) == 0 ? 0 : T.radius(body) * (1.001 + 0.1 * g.nextDouble());
        double floor = Math.max(1.02 * low, Draw.lowest(mu)) * (body.equals(T.SUN) ? 20 : 1);
        double a1 = T.log(g, floor * 1.02, floor * 12);
        double a2 = switch ((kind / 3) % 5) {
            case 0 -> a1 * (1 + 0.02 * g.nextGaussian());               // nearly the same orbit
            case 1 -> a1;                                               // ahead or behind on it
            case 2 -> Math.max(floor * 1.02, a1 / T.log(g, 1.1, 8));    // inward
            case 3 -> floor * T.log(g, 1.02, 1.2);                      // a slow distant craft, a fast low target
            default -> a1 * T.log(g, 1.1, 8);                           // outward
        };
        if ((kind / 3) % 5 == 3) {
            a1 = a2 * T.log(g, 4, 12);
        }
        a2 = Math.max(a2, floor * 1.02);
        Vector3 n1 = g.nextInt(4) == 0 ? T.v(0, 0, 1) : T.randomUnit(g);
        double tilt = switch (g.nextInt(4)) {
            case 0 -> 0;
            case 1 -> 0.2 * Math.abs(g.nextGaussian());
            case 2 -> T.log(g, 1e-4, 0.1);
            default -> Math.PI * g.nextDouble();
        };
        Vector3 n2 = T.unit(T.turn(n1, T.randomAcross(g, n1), tilt));
        StateVector craft = orbit(g, mu, a1, 0.749, floor, n1);
        StateVector target = (kind / 3) % 5 == 1 && g.nextInt(3) > 0
            ? Draw.coast(body, 0, craft, (long) (1e6 * Orbit.timeScale(a1, mu) * 2 * Math.PI * g.nextDouble()))
            : orbit(g, mu, a2, 0.749, floor, n2);
        double shorter = Math.min(period(craft, mu), period(target, mu));
        long longest = (long) (1e6 * shorter * T.log(g, 0.501, most));
        double span = 1e6 * shorter * T.log(g, 0.11, most);
        int parts = (int) Math.max(1, Math.min(span / (0.101e6 * shorter), g.nextInt(5) == 0 ? 40 : 1 + g.nextInt(6)));
        long t0 = g.nextInt(3) == 0 ? 0 : (long) T.log(g, 1, 1e15);
        long first = t0 + (g.nextInt(4) == 0 ? 0 : (long) (1e6 * shorter * 3 * g.nextDouble()));
        Vector3 offset = g.nextInt(3) == 0 ? Vector3.ZERO : T.randomUnit(g).scale(T.log(g, 10,
            g.nextInt(4) == 0 ? 1e-2 * craft.position().norm() : 2000));
        return request("random " + kind, new Craft(body, T.LARGE, new FlightState(t0, craft, 1000)), target,
            new RendezvousRequest(first, first + (long) span, parts, longest, low, offset));
    }

    /** R8's search range, for a target that coasts. */
    static String outside(Request r) {
        double mu = T.mu(r.craft.body());
        for (StateVector s : List.of(r.craft.state().state(), r.targetNow)) {
            Orbit o = new Orbit(s, mu);
            if (o.supported(1e-6) != 1 || !(o.e.value() <= 0.75) || !(o.q.value() > r.q.lowestDistance() * 1.000001)) {
                return "orbit";
            }
        }
        double micros = r.shorter * 1e6;
        long span = r.q.latest() - r.q.earliest();
        return r.q.longestFlight() >= 0.5 * micros && r.q.longestFlight() <= 34 * micros && span <= 34 * micros
            && (double) span / r.q.parts() >= 0.1 * micros ? null : "times";
    }

    /** The parts tile the request; items 1 to 5 hold of every transfer; best is the cheapest of all, the earliest if equal. */
    static void check(Request r, DepartureWindows w, T.Failures bad, T.Worst arrival) {
        RendezvousRequest q = r.q;
        bad.require(w.body().equals(r.craft.body()), () -> "R1: body " + w.body() + ": " + r);
        List<DepartureWindows.Part> parts = w.parts();
        if (parts.size() != q.parts()) {
            bad.add("R8: " + parts.size() + " parts: " + r);
            return;
        }
        BigInteger from = BigInteger.valueOf(q.earliest());
        BigInteger span = BigInteger.valueOf(q.latest()).subtract(from);
        Transfer best = null;
        for (int i = 0; i < parts.size(); i++) {
            DepartureWindows.Part p = parts.get(i);
            int n = i;
            long due = i == 0 ? q.earliest() : parts.get(i - 1).to();
            bad.require(p.from() == due, () -> "R8: part " + n + " starts at " + p.from() + ", not " + due + ": " + r);
            BigInteger end = from.add(span.multiply(BigInteger.valueOf(i + 1L)).divide(BigInteger.valueOf(q.parts())));
            long off = Math.abs(BigInteger.valueOf(p.to()).subtract(end).longValueExact());
            bad.require(off <= (i == parts.size() - 1 ? 0 : 1), () -> "R8: part " + n + " ends at " + p.to() + ", not "
                + end + ": " + r);
            if (p.cheapest().isPresent()) {
                Transfer x = p.cheapest().get();
                double e = Transfers.check(r.craft, r.target, q, p.from(), p.to(), x, bad, "part " + n + " of " + r);
                arrival.add(e, () -> x + " of " + r);
                if (best == null || x.totalDeltaV() < best.totalDeltaV()) {
                    best = x;
                }
            }
        }
        Optional<Transfer> cheapest = Optional.ofNullable(best);
        bad.require(w.best().equals(cheapest), () -> "R8: best is " + w.best() + ", not " + cheapest + ": " + r);
    }

    /** The cheapest known transfer of each part, proved in exact arithmetic; null where none is known. */
    static List<Transfer> reference(Request r, DepartureWindows w, int fineness) {
        Search s = Search.of(r.craft, r.target, r.q);
        long step = Math.max(1000, (long) (r.shorter * 1e6 / fineness));
        List<Transfer> all = new ArrayList<>();
        T.Failures own = new T.Failures();
        for (DepartureWindows.Part p : w.parts()) {
            Transfer x = s.cheapest(p.from(), p.to(), step, 12).map(f -> s.transfer(r.craft.body(), f)).orElse(null);
            if (x != null) {
                Transfers.check(r.craft, r.target, r.q, p.from(), p.to(), x, own, "suite defect, its own transfer: " + r);
            }
            all.add(x);
        }
        own.check("the suite's own search");
        return all;
    }

    /** The largest excess over the reference, for the reports. */
    record Excess(T.Worst part, T.Worst best) {
        Excess() {
            this(new T.Worst("part: excess over the cheapest known less 1 m/s, relative"),
                new T.Worst("best: excess over the cheapest known less 1 m/s, relative"));
        }
    }

    /** R8, cheapness. */
    static void cheap(Request r, DepartureWindows w, List<Transfer> known, T.Failures bad, Excess excess) {
        double least = Double.POSITIVE_INFINITY;
        Search s = Search.of(r.craft, r.target, r.q);
        for (int i = 0; i < known.size() && i < w.parts().size(); i++) {
            Transfer k = known.get(i);
            if (k == null) {
                continue;
            }
            int n = i;
            double due = k.totalDeltaV();
            least = Math.min(least, due);
            Transfer x = w.parts().get(i).cheapest().orElse(null);
            if (x == null) {
                double speed = s.speed(k.departure());
                bad.require(due >= 2 * speed * (1 - 1e-9), () -> "R8: part " + n + " has no transfer, but one costs " + due
                    + " m/s, less than twice " + speed + ": " + k + " of " + r);
                continue;
            }
            excess.part.add((x.totalDeltaV() - 1) / due - 1, () -> x + " against " + k + " in part " + n + " of " + r);
            bad.require(x.totalDeltaV() <= 1.05 * due + 1, () -> "R8: part " + n + " costs " + x.totalDeltaV()
                + " m/s, and one costs " + due + ": " + x + " against " + k + " of " + r);
        }
        double cheapest = least;
        if (w.best().isPresent() && cheapest < Double.POSITIVE_INFINITY) {
            Transfer x = w.best().get();
            excess.best.add((x.totalDeltaV() - 1) / cheapest - 1, () -> x + " of " + r);
            bad.require(x.totalDeltaV() <= 1.01 * cheapest + 1, () -> "R8: best costs " + x.totalDeltaV()
                + " m/s, and one costs " + cheapest + ": " + x + " of " + r);
        }
    }

    static Propulsion strong(double exhaust) {
        return new Propulsion(1000, 20000, exhaust);
    }
}
