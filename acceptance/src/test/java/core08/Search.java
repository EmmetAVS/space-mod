package core08;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.stream.IntStream;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * The suite's own search for cheap rendezvous, against which R8's cheapness is judged: every departure and
 * arrival on a grid {@code fineness} times as fine as the shorter period, with every number of turns, and then
 * the best of each number of turns improved in continuous time. What it finds are transfers, so it can only be
 * too dear, never too cheap; {@code Transfers.check} proves the ones that count in exact arithmetic.
 */
final class Search {
    static final double AWAY = Math.toRadians(2);

    record Found(long departure, long arrival, int turns, int branch, double cost, Vector3 first, Vector3 second) {}

    final double mu;
    final double lowest;
    final long longest;
    private final LongFunction<StateVector> craft;
    private final LongFunction<StateVector> point;

    Search(double mu, LongFunction<StateVector> craft, LongFunction<StateVector> point, double lowest, long longest) {
        this.mu = mu;
        this.craft = craft;
        this.point = point;
        this.lowest = lowest;
        this.longest = longest;
    }

    static Search of(Craft craft, Trajectory target, RendezvousRequest q) {
        double mu = T.mu(craft.body());
        Coast coast = Coast.of(new AstroState(craft.body(), craft.state().time(), craft.state().state()), mu);
        return new Search(mu,
            t -> coast.at(t) instanceof CoastResult.Success s ? s.state().state() : null,
            t -> point(target, craft.body(), t, q.offset()), q.lowestDistance(), q.longestFlight());
    }

    /** The state the craft should arrive with, or null. */
    static StateVector point(Trajectory target, String body, long t, Vector3 offset) {
        if (t < target.start() || !target.segment(t).body().equals(body)
            || !(target.at(t) instanceof TrajectoryResult.Success s)) {
            return null;
        }
        StateVector x = s.state().state();
        if (offset.equals(Vector3.ZERO)) {
            return x;
        }
        Vector3 h = x.position().cross(x.velocity());
        if (!(h.norm() > 0)) {
            return null;
        }
        Vector3 p = T.unit(x.velocity());
        Vector3 n = T.unit(h);
        return new StateVector(x.position().plus(p.scale(offset.x())).plus(n.scale(offset.y()))
            .plus(p.cross(n).scale(offset.z())), x.velocity());
    }

    double speed(long t) {
        return craft.apply(t).velocity().norm();
    }

    private double cost(Lam.Pair p, double x, StateVector from, StateVector to) {
        double dv1 = across(from.velocity(), p.u1, p.across1, p.radial1(x), p.momentum(x) / p.r1);
        double dv2 = across(to.velocity(), p.u2, p.across2, p.radial2(x), p.momentum(x) / p.r2);
        return dv1 + dv2;
    }

    private static double across(Vector3 v, Vector3 u, Vector3 w, double radial, double along) {
        double x = u.x() * radial + w.x() * along - v.x();
        double y = u.y() * radial + w.y() * along - v.y();
        double z = u.z() * radial + w.z() * along - v.z();
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** The cost of one transfer, or infinity if it is not one that counts. */
    private double cost(long departure, long arrival, int turns, int branch) {
        if (arrival <= departure || arrival - departure > longest) {
            return Double.POSITIVE_INFINITY;
        }
        StateVector a = craft.apply(departure);
        StateVector b = point.apply(arrival);
        if (a == null || b == null) {
            return Double.POSITIVE_INFINITY;
        }
        Lam.Pair p = pair(a, b);
        double x = p == null ? Double.NaN : p.fast((arrival - departure) / 1e6, turns, branch);
        return Double.isNaN(x) || !(p.least(mu, x, turns) >= lowest) ? Double.POSITIVE_INFINITY : cost(p, x, a, b);
    }

    private Lam.Pair pair(StateVector a, StateVector b) {
        Lam.Pair p = new Lam.Pair(mu, a.position(), b.position(), a.position().cross(a.velocity()));
        return Math.abs(p.sine) < Math.sin(AWAY) ? null : p;
    }

    /** The cheapest transfer departing in [from, to]; {@code step} in microseconds. */
    Optional<Found> cheapest(long from, long to, long step, int keep) {
        int n = (int) Math.max(1, Math.ceilDiv(to - from, step));
        long flights = Math.ceilDiv(longest, step);
        StateVector[] points = new StateVector[Math.toIntExact(n + flights + 2)];
        long[] at = new long[points.length];
        IntStream.range(0, points.length).parallel().forEach(j -> {
            at[j] = from + j * step;
            points[j] = point.apply(at[j]);
        });
        Map<Integer, Found> best = IntStream.rangeClosed(0, n).parallel().mapToObj(i -> {
            Map<Integer, Found> mine = new HashMap<>();
            long departure = i == n ? to : from + i * step;
            StateVector a = craft.apply(departure);
            if (a == null) {
                return mine;
            }
            for (int j = i; j < points.length && at[j] - departure <= longest; j++) {
                if (at[j] > departure && points[j] != null) {
                    look(mine, departure, at[j], a, points[j]);
                }
            }
            StateVector last = point.apply(departure + longest);
            if (last != null) {
                look(mine, departure, departure + longest, a, last);
            }
            return mine;
        }).reduce(new HashMap<>(), (p, q) -> {
            Map<Integer, Found> both = new HashMap<>(p);
            q.forEach((k, f) -> both.merge(k, f, (f1, f2) -> f1.cost <= f2.cost ? f1 : f2));
            return both;
        });
        List<Found> few = new ArrayList<>(best.values());
        few.sort(Comparator.comparingDouble(Found::cost));
        return few.stream().limit(keep).map(f -> improve(f, from, to, step))
            .min(Comparator.comparingDouble(Found::cost)).map(this::whole);
    }

    private void look(Map<Integer, Found> mine, long departure, long arrival, StateVector a, StateVector b) {
        Lam.Pair p = pair(a, b);
        if (p == null) {
            return;
        }
        double seconds = (arrival - departure) / 1e6;
        int most = (int) Math.min(100_000, seconds * p.unit / Math.PI);
        for (int turns = 0; turns <= most; turns++) {
            for (int branch = 0; branch < (turns == 0 ? 1 : 2); branch++) {
                double x = p.fast(seconds, turns, branch);
                if (Double.isNaN(x)) {
                    continue;
                }
                double cost = cost(p, x, a, b);
                int key = 2 * turns + branch;
                Found now = mine.get(key);
                if ((now == null || cost < now.cost) && p.least(mu, x, turns) >= lowest) {
                    mine.put(key, new Found(departure, arrival, turns, branch, cost, null, null));
                }
            }
        }
    }

    private Found improve(Found f, long from, long to, long step) {
        long d = f.departure;
        long a = f.arrival;
        double cost = f.cost;
        long[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (long h = step / 2; h >= 1000; ) {
            boolean better = false;
            for (long[] w : ways) {
                long d2 = Math.min(to, Math.max(from, d + w[0] * h));
                long a2 = Math.min(d2 + longest, a + w[1] * h);
                double c = cost(d2, a2, f.turns, f.branch);
                if (c < cost) {
                    d = d2;
                    a = a2;
                    cost = c;
                    better = true;
                }
            }
            if (!better) {
                h /= 2;
            }
        }
        return new Found(d, a, f.turns, f.branch, cost, null, null);
    }

    /** With the velocities just after the departure and just before the arrival. */
    private Found whole(Found f) {
        Lam.Pair p = pair(craft.apply(f.departure), point.apply(f.arrival));
        double x = p.fast((f.arrival - f.departure) / 1e6, f.turns, f.branch);
        return new Found(f.departure, f.arrival, f.turns, f.branch, f.cost, p.velocity1(x), p.velocity2(x));
    }

    Transfer transfer(String body, Found f) {
        StateVector a = craft.apply(f.departure);
        StateVector b = point.apply(f.arrival);
        ManoeuvreNode one = ManoeuvreNode.between(f.departure, a, f.first);
        ManoeuvreNode two = ManoeuvreNode.between(f.arrival, new StateVector(b.position(), f.second), b.velocity());
        return new Transfer(body, f.departure, f.arrival, f.turns, List.of(one, two),
            one.deltaV().norm() + two.deltaV().norm());
    }
}
