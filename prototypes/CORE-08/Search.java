package proto;

import java.util.*;
import java.util.function.LongFunction;
import spacemod.orbit.*;

/** Cheapest two-impulse rendezvous for each equal part of a range of departures. */
final class Search {
    record Found(double cost, long departure, long arrival, int revolutions, boolean high, Lambert.Leg leg) {}

    final double mu, floor;
    final LongFunction<StateVector> chaser, target;
    final long from, to, maxFlight;
    final int maxRev;
    long solves;
    /** The cheapest permitted place seen since the last reset. */
    double permitted;
    long permittedDeparture, permittedArrival;
    static final int SEEDS = Integer.getInteger("seeds", 40), APART = Integer.getInteger("apart", 2);

    Search(double mu, double floor, LongFunction<StateVector> chaser, LongFunction<StateVector> target,
            long from, long to, long maxFlight, int maxRev) {
        this.mu = mu; this.floor = floor; this.chaser = chaser; this.target = target;
        this.from = from; this.to = to; this.maxFlight = maxFlight; this.maxRev = maxRev;
    }

    /** Instants spaced by a fraction of the time a circular orbit takes at the current distance. */
    long[] grid(LongFunction<StateVector> path, long a, long b, double perTurn) {
        List<Long> out = new ArrayList<>();
        for (long t = a; t < b; ) {
            out.add(t);
            double r = path.apply(t).position().norm();
            t += Math.max(1, (long) (2 * Math.PI * Math.sqrt(r * r * r / mu) / perTurn * 1e6));
        }
        out.add(b);
        return out.stream().mapToLong(Long::longValue).toArray();
    }

    double cost(StateVector c, StateVector g, long dep, long arr, int n, boolean high, Lambert.Leg[] keep) {
        solves++;
        Vector3 h = c.position().cross(c.velocity());
        Lambert.Leg l = Lambert.solve(mu, c.position(), g.position(), (arr - dep) / 1e6, h, n, high);
        if (l == null) return Double.POSITIVE_INFINITY;
        double total = l.v1().minus(c.velocity()).norm() + g.velocity().minus(l.v2()).norm();
        if (!(total < Double.POSITIVE_INFINITY)) return Double.POSITIVE_INFINITY;
        if (lowest(c.position(), l, g.position(), n) < floor) return Double.POSITIVE_INFINITY;
        if (total < permitted) {
            permitted = total;
            permittedDeparture = dep;
            permittedArrival = arr;
        }
        if (keep != null) keep[0] = l;
        return total;
    }

    double lowest(Vector3 r1, Lambert.Leg l, Vector3 r2, int n) {
        double ends = Math.min(r1.norm(), r2.norm());
        if (n == 0 && !(r1.dot(l.v1()) < 0 && r2.dot(l.v2()) > 0)) {
            // Without passing periapsis; an ellipse flown outwards then inwards never does. More than
            // half a turn that starts outwards and ends outwards passes both apsides.
            boolean out1 = r1.dot(l.v1()) >= 0, out2 = r2.dot(l.v2()) >= 0;
            boolean passes = out1 == out2 && longWay(r1, l, r2);
            if (!passes) return ends;
        }
        double h2 = sq(r1.cross(l.v1()).norm()), v2 = l.v1().dot(l.v1());
        double e = Math.sqrt(Math.max(0, 1 + (v2 - 2 * mu / r1.norm()) * h2 / (mu * mu)));
        return Math.min(ends, h2 / mu / (1 + e));
    }

    boolean longWay(Vector3 r1, Lambert.Leg l, Vector3 r2) {
        return r1.cross(r2).dot(r1.cross(l.v1())) < 0;
    }

    static double sq(double x) { return x * x; }

    record Seed(double cost, double real, int i, int j, int n, boolean high) {}

    /** Each part is a search of its own, so that its grid has points on both its edges. */
    Found[] slices(int count, double perTurn, boolean refine) {
        Found[] all = new Found[count];
        for (int i = 0; i < count; i++) {
            long lo = from + (to - from) / count * i, hi = i == count - 1 ? to : from + (to - from) / count * (i + 1);
            Search one = new Search(mu, floor, chaser, target, lo, hi, maxFlight, maxRev);
            all[i] = one.part(1, perTurn, refine)[0];
            solves += one.solves;
        }
        return all;
    }

    private Found[] part(int count, double perTurn, boolean refine) {
        long[] dep = grid(chaser, from, to, perTurn);
        long[] arr = grid(target, from, to + maxFlight, perTurn);
        // Arrivals must also resolve the transfer, which is about as fast as the chaser.
        long[] alsoArr = grid(chaser, from, to + maxFlight, perTurn);
        if (alsoArr.length > arr.length) arr = alsoArr;
        StateVector[] cs = new StateVector[dep.length], ts = new StateVector[arr.length];
        for (int i = 0; i < dep.length; i++) cs[i] = chaser.apply(dep[i]);
        for (int j = 0; j < arr.length; j++) ts[j] = target.apply(arr[j]);
        List<List<Seed>> seeds = new ArrayList<>();
        for (int i = 0; i < count; i++) seeds.add(new ArrayList<>());
        double[] cheapest = new double[count];
        Arrays.fill(cheapest, Double.POSITIVE_INFINITY);
        double[] rc = radii(cs), rt = radii(ts), vc = speeds(cs), vt = speeds(ts);
        int most = 0;
        for (int i = 0; i < dep.length; i++) for (int j = 0; j < arr.length; j++) {
            long f = arr[j] - dep[i];
            if (f > 0 && f <= maxFlight) most = Math.max(most, mostTurns(rc[i], rt[j], f));
        }
        most = Math.min(most, maxRev);
        double[][] cost = new double[dep.length][arr.length];
        for (int k = 0; k < 1 + 2 * most; k++) {
            int n = (k + 1) / 2;
            boolean high = k % 2 == 0;
            for (int i = 0; i < dep.length; i++) {
                int s = slice(dep[i], count);
                double step = 2 * Math.PI * Math.sqrt(rc[i] * rc[i] * rc[i] / mu) / perTurn * 1e6;
                for (int j = 0; j < arr.length; j++) {
                    long f = arr[j] - dep[i];
                    cost[i][j] = Double.POSITIVE_INFINITY;
                    if (f <= 0 || f > maxFlight || n > mostTurns(rc[i], rt[j], f + (long) step)) continue;
                    if (PRUNE && n > 0 && 0.8 * least(n, f, step, rc[i], vc[i], rt[j], vt[j]) > cheapest[s]) continue;
                    cost[i][j] = cost(cs[i], ts[j], dep[i], arr[j], n, high, null);
                    cheapest[s] = Math.min(cheapest[s], cost[i][j]);
                }
            }
            for (int i = 0; i < dep.length; i++) for (int j = 0; j < arr.length; j++) {
                double c = cost[i][j];
                int s = slice(dep[i], count);
                if (!(c <= 4 * cheapest[s])) continue;
                boolean low = true;
                for (int x = Math.max(0, i - 1); x <= Math.min(dep.length - 1, i + 1) && low; x++)
                    for (int y = Math.max(0, j - 1); y <= Math.min(arr.length - 1, j + 1); y++)
                        if (cost[x][y] < c) { low = false; break; }
                // The best of a part may lie at its edge, where the cell is not a minimum of the grid.
                seeds.get(s).add(new Seed(low ? c * 0.5 : c, c, i, j, n, high));
            }
        }
        Found[] best = new Found[count];
        for (int s = 0; s < count; s++) {
            List<Seed> list = seeds.get(s);
            list.sort(Comparator.comparingDouble(Seed::cost));
            List<Seed> used = new ArrayList<>();
            for (Seed e : list) {
                if (used.size() == SEEDS) break;
                // Spread the starting points: neighbours lead to the same minimum.
                if (used.stream().anyMatch(o -> o.n == e.n && o.high == e.high
                        && Math.abs(o.i - e.i) <= APART && Math.abs(o.j - e.j) <= APART)) continue;
                used.add(e);
                long lo = from + (to - from) / count * s, hi = s == count - 1 ? to : from + (to - from) / count * (s + 1);
                long d0 = Math.max(lo, Math.min(hi, dep[e.i])), a0 = arr[e.j];
                Found f = refine ? polish(e, d0, a0, lo, hi, perTurn)
                        : new Found(e.real, d0, a0, e.n, e.high, null);
                if (f != null && (best[s] == null || f.cost < best[s].cost)) best[s] = f;
            }
        }
        return best;
    }

    static final int ROUNDS = Integer.getInteger("rounds", 3), SHRINK = Integer.getInteger("shrink", 8);
    static final boolean CLAMP = !Boolean.getBoolean("noclamp");
    static final boolean PRUNE = !Boolean.getBoolean("noprune");

    /**
     * No more turns fit: with a whole turn the arc reaches its periapsis, not below the floor, and its
     * apoapsis, not below either end, so its period is at least that of the ellipse between them.
     */
    int mostTurns(double r1, double r2, long flight) {
        double a = (floor + Math.max(r1, r2)) / 2;
        return (int) Math.min(100_000, flight / 1e6 / (2 * Math.PI * Math.sqrt(a * a * a / mu)));
    }

    /**
     * A lower limit on the cost with n whole turns. The period lies between flight/(n + 1) and
     * flight/n, which limits the speeds at both ends by the energy equation; widened by a grid step.
     */
    double least(int n, long flight, double step, double r1, double v1, double r2, double v2) {
        double lo = axis((flight - step) / 1e6 / (n + 1)), hi = axis((flight + step) / 1e6 / n);
        return gap(r1, v1, lo, hi) + gap(r2, v2, lo, hi);
    }

    double axis(double period) {
        return Math.cbrt(mu * sq(Math.max(0, period) / (2 * Math.PI)));
    }

    double gap(double r, double v, double lo, double hi) {
        double slow = Math.sqrt(Math.max(0, mu * (2 / r - 1 / lo))), fast = Math.sqrt(Math.max(0, mu * (2 / r - 1 / hi)));
        return Math.max(0, Math.max(slow - v, v - fast));
    }

    static double[] radii(StateVector[] s) { return Arrays.stream(s).mapToDouble(x -> x.position().norm()).toArray(); }

    static double[] speeds(StateVector[] s) { return Arrays.stream(s).mapToDouble(x -> x.velocity().norm()).toArray(); }

    double step(StateVector s, double perTurn) {
        double r = s.position().norm();
        return 2 * Math.PI * Math.sqrt(r * r * r / mu) / perTurn * 1e6;
    }

    int slice(long t, int count) {
        return (int) Math.min(count - 1, (t - from) / ((to - from) / count));
    }

    /** Nelder and Mead's simplex over departure and arrival, restarted twice. */
    Found polish(Seed e, long d0, long a0, long lo, long hi, double perTurn) {
        // Each instant in steps of its own path: a target low and fast passes while a high chaser barely moves.
        double step = 0.6 * step(chaser.apply(d0), perTurn), stepA = 0.6 * Math.min(step(target.apply(a0), perTurn), step / 0.6);
        double[][] p = null;
        double bd = d0, ba = a0;
        permitted = Double.POSITIVE_INFINITY;
        for (int round = 0; round < ROUNDS; round++, step /= SHRINK, stepA /= SHRINK) {
            double sd = bd + step > hi ? -step : step;
            p = new double[][] {{bd, ba, 0}, {bd + sd, ba, 0}, {bd, ba + stepA, 0}};
            for (double[] q : p) q[2] = value(e, q, lo, hi);
            for (int it = 0; it < 60; it++) {
                Arrays.sort(p, Comparator.comparingDouble(q -> q[2]));
                if (Math.abs(p[2][0] - p[0][0]) / step + Math.abs(p[2][1] - p[0][1]) / stepA < 1e-4) break;
                double cx = (p[0][0] + p[1][0]) / 2, cy = (p[0][1] + p[1][1]) / 2;
                double[] x = at(e, cx, cy, p[2], 1, lo, hi);
                if (x[2] < p[0][2]) {
                    double[] y = at(e, cx, cy, p[2], 2, lo, hi);
                    p[2] = y[2] < x[2] ? y : x;
                } else if (x[2] < p[1][2]) p[2] = x;
                else {
                    double[] y = at(e, cx, cy, p[2], x[2] < p[2][2] ? 0.5 : -0.5, lo, hi);
                    if (y[2] < Math.min(x[2], p[2][2])) p[2] = y;
                    else for (int k = 1; k < 3; k++) {
                        p[k][0] = (p[k][0] + p[0][0]) / 2;
                        p[k][1] = (p[k][1] + p[0][1]) / 2;
                        p[k][2] = value(e, p[k], lo, hi);
                    }
                }
            }
            Arrays.sort(p, Comparator.comparingDouble(q -> q[2]));
            bd = p[0][0];
            ba = p[0][1];
        }
        if (permitted == Double.POSITIVE_INFINITY) return null;
        long d = permittedDeparture, a = permittedArrival;
        Lambert.Leg[] keep = new Lambert.Leg[1];
        double c = a <= d || a - d > maxFlight ? Double.POSITIVE_INFINITY
                : cost(chaser.apply(d), target.apply(a), d, a, e.n, e.high, keep);
        return keep[0] == null ? null : new Found(c, d, a, e.n, e.high, keep[0]);
    }

    double[] at(Seed e, double cx, double cy, double[] worst, double f, long lo, long hi) {
        double[] q = {cx + f * (cx - worst[0]), cy + f * (cy - worst[1]), 0};
        q[2] = value(e, q, lo, hi);
        return q;
    }

    double value(Seed e, double[] q, long lo, long hi) {
        // Off the edge of the part, use the edge: its best is often there.
        q[0] = Math.max(lo, Math.min(hi, q[0]));
        if (CLAMP) q[1] = Math.min(q[1], q[0] + maxFlight);
        long d = Math.round(q[0]), a = Math.min(Math.round(q[1]), d + (CLAMP ? maxFlight : Long.MAX_VALUE - d));
        if (a <= d || a - d > maxFlight) return Double.POSITIVE_INFINITY;
        return cost(chaser.apply(d), target.apply(a), d, a, e.n, e.high, null);
    }
}
