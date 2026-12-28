package core08;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.trajectory.Trajectory;

/**
 * What the verifier's own {@code spacemod.plan} takes from the suite's solver and search, and the ways in which
 * it is wrong on purpose: {@code -Dcore08.standin=<mode>}. Never on a candidate.
 */
public final class StandIn {
    private StandIn() {}

    public static boolean is(String mode) {
        return System.getProperty("core08.standin", "right").equals(mode);
    }

    public static List<double[]> lambert(double mu, Vector3 from, Vector3 to, long micros, Vector3 normal, int turns) {
        List<double[]> out = new ArrayList<>();
        Lam.Pair p = new Lam.Pair(mu, from, to, is("lambert-short") ? from.cross(to) : normal);
        for (double x : p.all(micros / 1e6, turns)) {
            Vector3 a = p.velocity1(x);
            Vector3 b = p.velocity2(x);
            out.add(polish(mu, from, to, micros, new double[] {a.x(), a.y(), a.z(), b.x(), b.y(), b.z()}));
        }
        out.sort(java.util.Comparator.comparingDouble(v -> v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
        if (is("lambert-order")) {
            java.util.Collections.reverse(out);
        }
        if (is("lambert-one") && out.size() > 1) {
            out.remove(1);
        }
        if (is("lambert-loose")) {
            out.forEach(v -> v[0] += 1e-6 * Math.abs(v[0]));
        }
        return out;
    }

    /** One Newton step on the exact motion where the solver's rounding shows. */
    private static double[] polish(double mu, Vector3 from, Vector3 to, long micros, double[] v) {
        double[] s = {from.x(), from.y(), from.z(), v[0], v[1], v[2]};
        for (double c : v) {
            if (!Double.isFinite(c) || Math.abs(c) > 1e100) {
                return v;
            }
        }
        Orbit o = new Orbit(s, mu);
        if (o.supported(1e-5) != 1) {
            return v;
        }
        Big t = Orbit.seconds(java.math.BigInteger.valueOf(micros));
        Orbit.State met = o.after(t);
        Big[] miss = Orbit.minus(Ideal.big(to), met.r());
        double limit = 0.001 + 1e-8 * Math.max(from.norm(), to.norm());
        double off = Orbit.norm(miss).value();
        if (off < 0.01 * limit || off > 100 * limit) {
            return v;
        }
        Big[][] m = new Big[3][];
        Big h = Big.of(1e-12 * Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
        for (int i = 0; i < 3; i++) {
            Orbit.State start = o.start();
            Big[] w = start.v().clone();
            w[i] = w[i].add(h);
            m[i] = Orbit.times(Orbit.minus(new Orbit(new Orbit.State(start.r(), w), mu).after(t).r(), met.r()),
                Big.ONE.div(h));
        }
        Big det = Orbit.dot(m[0], Orbit.cross(m[1], m[2]));
        if (det.signum() == 0) {
            return v;
        }
        double[] out = v.clone();
        for (int i = 0; i < 3; i++) {
            Big[] c = Orbit.cross(m[(i + 1) % 3], m[(i + 2) % 3]);
            out[i] = Big.of(v[i]).add(Orbit.dot(miss, c).div(det)).value();
        }
        met = new Orbit(new double[] {from.x(), from.y(), from.z(), out[0], out[1], out[2]}, mu).after(t);
        for (int i = 0; i < 3; i++) {
            out[i + 3] = met.v()[i].value();
        }
        // Half a turn away no velocity mends a miss across the plane.
        double moved = Math.hypot(Math.hypot(out[0] - v[0], out[1] - v[1]), out[2] - v[2]);
        return Transfers.apart(met.r(), to) < off && moved < 1e-6 * Math.abs(h.value() * 1e12) ? out : v;
    }

    /** The states just before the nodes that count, from the exact intended path. */
    public static final class Exact {
        private final Ideal ideal;

        /** {@code every}: with the nodes from 1e-9 m/s, else from 0.001 m/s. */
        public Exact(Craft craft, List<spacemod.plan.ManoeuvreNode> nodes, boolean every) {
            ideal = every ? Ideal.every(craft, nodes) : new Ideal(craft, nodes);
        }

        public spacemod.orbit.StateVector before(int k) {
            return k < ideal.before.size() ? Transfers.doubles(ideal.before.get(k)) : null;
        }
    }

    public static final class Rendezvous {
        private final Craft craft;
        private final Trajectory target;
        private final RendezvousRequest asked;
        private final Search search;
        private final long step;
        private final double period;

        public Rendezvous(Craft craft, Trajectory target, RendezvousRequest q) {
            this.craft = craft;
            this.target = target;
            asked = is("no-offset") ? with(q, q.lowestDistance(), Vector3.ZERO)
                : is("through-the-body") ? with(q, 0, q.offset()) : q;
            double mu = T.mu(craft.body());
            double shortest = period(new Orbit(craft.state().state(), mu));
            long t = Math.max(target.start(), q.earliest());
            if (target.at(t) instanceof spacemod.trajectory.TrajectoryResult.Success s) {
                shortest = Math.min(shortest, period(new Orbit(s.state().state(), mu)));
            }
            double grid = shortest * 1e6 / (is("coarse") ? 4 : 61);
            period = 1e6 * shortest;
            // Outside the search range: shorter flights and only the start of a part, to end in time.
            long longest = (long) Math.max(1, Math.min(q.longestFlight(), 36e6 * shortest));
            search = Search.of(craft, target, new RendezvousRequest(q.earliest(), q.latest(), q.parts(), longest,
                asked.lowestDistance(), asked.offset()));
            step = (long) Math.max(1000, grid);
        }

        private static double period(Orbit o) {
            return o.period == null ? 1e12 : o.period.value();
        }

        private static RendezvousRequest with(RendezvousRequest q, double lowest, Vector3 offset) {
            return new RendezvousRequest(q.earliest(), q.latest(), q.parts(), q.longestFlight(), lowest, offset);
        }

        public Optional<Transfer> cheapest(long from, long end) {
            boolean wide = (double) asked.latest() - asked.earliest() > 36 * period;
            long to = wide ? (long) Math.min(end, from + (period < 1e12 ? 0.05 * period : 1e9)) : end;
            return search.cheapest(from, to, step, is("coarse") ? 1 : 24).filter(f -> !is("no-turns") || f.turns() == 0)
                .filter(f -> f.cost() < 1e7)
                .map(f -> search.transfer(craft.body(), f)).filter(x -> {
                    T.Failures bad = new T.Failures();
                    Transfers.check(craft, target, asked, from, to, x, bad, "");
                    return bad.count() == 0;
                });
        }
    }
}
