package spacemod.plan;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * The verifier's own planner: damped least squares on the start, the throttle, the direction and its turning,
 * so that the state at the burn's end and the state it leads to at the next node are the intended ones.
 */
public final class ManoeuvrePlanner {
    private final BodyCatalog catalog;

    public ManoeuvrePlanner(BodyCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    private static StateVector at(Coast c, long t) {
        return c.at(t) instanceof CoastResult.Success s ? s.state().state() : null;
    }

    /** R2: a burn for every node from 1e-9 m/s, or else for those from 0.001 m/s. */
    public PlanResult plan(Craft craft, List<ManoeuvreNode> all) {
        Objects.requireNonNull(craft, "craft");
        List<ManoeuvreNode> nodes = List.copyOf(all);
        boolean tiny = nodes.stream().anyMatch(n -> n.deltaV().norm() >= 1e-9 && n.deltaV().norm() < 0.001);
        if (!tiny || core08.StandIn.is("old-threshold")) {
            return attempt(craft, nodes, 0.001);
        }
        PlanResult first = attempt(craft, nodes, 1e-9);
        if (first instanceof PlanResult.Success || core08.StandIn.is("one-attempt")) {
            return first;
        }
        PlanResult second = attempt(craft, nodes, core08.StandIn.is("keeps-some") ? 1e-6 : 0.001);
        return core08.StandIn.is("first-failure") && second instanceof PlanResult.Failure ? first : second;
    }

    private PlanResult attempt(Craft craft, List<ManoeuvreNode> nodes, double smallest) {
        double mu = catalog.body(craft.body()).mu();
        long last = craft.state().time();
        for (int i = 0; i < nodes.size(); i++) {
            long t = nodes.get(i).time();
            if (i == 0 ? t < last : t <= last) {
                throw new IllegalArgumentException("node times");
            }
            last = t;
        }
        Propulsion e = craft.propulsion();
        double flow = e.maxThrust() / e.exhaustVelocity();
        List<Burn> burns = new ArrayList<>();
        List<ManoeuvreNode> used = new ArrayList<>();
        List<StateVector> intended = new ArrayList<>();
        Coast path = Coast.of(new AstroState(craft.body(), craft.state().time(), craft.state().state()), mu);
        core08.StandIn.Exact exact = new core08.StandIn.Exact(craft, nodes, smallest < 0.001);
        int counted = -1;
        FlightState base = craft.state();       // the craft at the end of the last burn
        for (int i = 0; i < nodes.size(); i++) {
            ManoeuvreNode node = nodes.get(i);
            double dv = node.deltaV().norm();
            if (dv < smallest) {
                continue;
            }
            StateVector before = core08.StandIn.is("aim-from-actual") ? at(path, node.time()) : exact.before(++counted);
            if (before == null || ManoeuvreNode.axes(before) == null) {
                return fail(craft, PlanFailure.NO_STATE, i);
            }
            Vector3 change = node.inertial(before);
            StateVector after = new StateVector(before.position(), before.velocity().plus(change));
            if (!change.isFinite() || !after.velocity().isFinite()) {
                return fail(craft, PlanFailure.INSUFFICIENT_PROPELLANT, i);
            }
            Coast next = Coast.of(new AstroState(craft.body(), node.time(), after), mu);
            double mass = e.dryMass() + base.propellant();
            double need = -mass * Math.expm1(-dv / e.exhaustVelocity());
            if (need > base.propellant()) {
                return fail(craft, PlanFailure.INSUFFICIENT_PROPELLANT, i);
            }
            double seconds = need / flow;
            if (seconds / 2 > (node.time() - base.time()) / 1e6) {
                return fail(craft, PlanFailure.NO_TIME, i);
            }
            // Too long a burn is not tried: R10 leaves 30 s, and the integrator may need them.
            double r = before.position().norm();
            if (!core08.StandIn.is("loose") && (seconds > 21_000 || seconds * Math.sqrt(mu / r / r / r) > 3
                || Math.sqrt(r * r * r / mu) < 50 || r > 2e13 || e.maxThrust() / (mass - need) > 1000
                || Math.max(before.velocity().norm(), after.velocity().norm()) > 3e6)) {
                return fail(craft, PlanFailure.NO_BURN_FOUND, i);
            }
            long ahead = 0;
            for (int j = i + 1; j < nodes.size() && ahead == 0; j++) {
                ahead = nodes.get(j).deltaV().norm() < smallest ? 0 : nodes.get(j).time();
            }
            StateVector there = ahead == 0 || core08.StandIn.is("aim-from-actual") || core08.StandIn.is("no-look-ahead")
                ? null : exact.before(counted + 1);
            Burn burn = null;
            for (double weight : there == null ? new double[] {1} : new double[] {10, 3, 1.2}) {
                burn = burn != null ? burn
                    : burn(mu, e, base, node.time(), change, seconds, next, there == null ? 0 : ahead, there, weight);
            }
            if (burn == null) {
                return fail(craft, PlanFailure.NO_BURN_FOUND, i);
            }
            FlightState end = state(new FlightPath(mu, e, base, List.of(burn)), burn.end());
            burns.add(burn);
            used.add(node);
            intended.add(at(next, burn.end()));
            base = end;
            path = core08.StandIn.is("aim-from-actual")
                ? Coast.of(new AstroState(craft.body(), burn.end(), end.state()), mu) : next;
        }
        PoweredTrajectory flown = new PoweredTrajectory(catalog, craft.body(), e, craft.state(), burns,
            core08.StandIn.is("accuracy-lost"));
        List<PlannedBurn> planned = new ArrayList<>();
        for (int i = 0; i < burns.size(); i++) {
            Burn b = burns.get(i);
            TrajectoryResult.Success s0 = (TrajectoryResult.Success) flown.at(b.start());
            TrajectoryResult.Success s1 = (TrajectoryResult.Success) flown.at(b.end());
            double p0 = s0.propellant().getAsDouble();
            double p1 = s1.propellant().getAsDouble();
            AstroState meant = new AstroState(craft.body(), b.end(), intended.get(i));
            planned.add(new PlannedBurn(used.get(i), b, core08.StandIn.is("intended-is-predicted") ? s1.state() : meant,
                core08.StandIn.is("predicted-is-intended") ? meant : s1.state(), p0 - p1, p1));
        }
        return new PlanResult.Success(new ManoeuvrePlan(craft, planned, flown));
    }

    private static PlanResult fail(Craft craft, PlanFailure reason, int node) {
        return new PlanResult.Failure(craft.body(), reason, core08.StandIn.is("failure-index") ? 0 : node,
            reason + " at node " + node);
    }

    private static FlightState state(FlightPath path, long t) {
        return path.at(t) instanceof FlightResult.Success s ? s.state() : null;
    }

    /** Unknowns: shift of the start (s), change of the thrust time (relative), two tilts, two turning rates. */
    private Burn build(double[] x, long node, double lead, double seconds, Vector3 d, Vector3 a, Vector3 b, long after) {
        double thrust = seconds * (1 + x[1]);
        double micros = thrust * 1e6;
        if (!(micros > 0 && micros < 9e17)) {
            return null;
        }
        long length = (long) Math.ceil(micros) + (long) x[7];
        double shift = Math.max(-0.4 * seconds - 4e-4, Math.min(0.4 * seconds + 4e-4, x[0]));
        double startAt = (shift - lead) * 1e6;
        if (!(Math.abs(startAt) < 9e17)) {
            return null;
        }
        long start = Math.max(after, node + Math.round(startAt) + (long) x[6]);
        if (start > Long.MAX_VALUE - length - 1 || start < 0) {
            return null;
        }
        Vector3 dir = d.plus(a.scale(x[2])).plus(b.scale(x[3]));
        dir = dir.scale(1 / dir.norm());
        Vector3 turn = b.scale(x[4] / seconds).plus(a.scale(x[5] / seconds));
        // CORE-06 R7 keeps the flag only up to 10 rad/s, which the fit of a burn of microseconds would pass.
        if (core08.StandIn.is("no-turning") || turn.norm() > 9) {
            turn = Vector3.ZERO;
        }
        return new Burn(start, start + length, Math.min(1, micros / length), dir, turn);
    }

    private Burn burn(double mu, Propulsion e, FlightState base, long node, Vector3 change, double seconds, Coast next,
            long ahead, StateVector there, double weight) {
        double dv = change.norm();
        Vector3 d = change.scale(1 / dv);
        Vector3 across = d.cross(Math.abs(d.x()) < 0.6 ? new Vector3(1, 0, 0) : new Vector3(0, 1, 0));
        Vector3 a = across.scale(1 / across.norm());
        Vector3 b = d.cross(a);
        // The distance gained by the burn is that of a change of velocity `lead` after its start.
        double ve = e.exhaustVelocity();
        double q = dv / ve;
        double lead = seconds * (q < 1e-4 ? 0.5 + q / 12 : 1 / -Math.expm1(-q) - 1 / q);
        if (core08.StandIn.is("start-at-node")) {
            lead = 0;
        }
        double[] x = new double[8];         // the last two: whole microseconds added to the start and the length
        double[] scale = {1e-3 * seconds + 2e-6, 1e-5, 1e-5, 1e-5, 1e-3, 1e-3};
        double first = lead;
        Function<double[], Burn> made = y -> build(y, node, first, seconds, d, a, b, base.time());
        if (core08.StandIn.is("impulsive") || core08.StandIn.is("start-at-node")) {
            return made.apply(x);
        }
        // First the end of the burn alone, then the next node too, then with a start on a whole microsecond.
        Function<double[], double[]> alone = y -> residual(mu, e, base, made.apply(y), next, 0, null, y, seconds, weight);
        Function<double[], double[]> both = there == null ? alone
            : y -> residual(mu, e, base, made.apply(y), next, ahead, there, y, seconds, weight);
        x = descend(alone, x, scale, false);
        // The next node is periods away: the end state moves the arrival so far that the fit above is linear only
        // for steps of a few thousand steps of a double. The orbit's energy, which fixes the period, is linear
        // over any step, so it is fitted first.
        double step = Math.ulp(next.anchor().state().velocity().norm()) / dv;
        double[] fine = scale.clone();
        for (int k = 1; k < 6; k++) {
            fine[k] = Math.min(scale[k], 1000 * step);
        }
        if (x != null && there != null && !core08.StandIn.is("no-look-ahead")) {
            double arrival = Math.abs(energy(mu, there)) + 1e-6 * mu / there.position().norm();
            double per = (ahead - node) / 1e6 * 1.5 * there.velocity().norm() / arrival
                / (0.1 + 4e-12 * there.position().norm());
            Function<double[], double[]> period = y -> {
                double[] f = alone.apply(y);
                Burn m = made.apply(y);
                if (f == null || m == null) {
                    return null;
                }
                FlightState end = state(new FlightPath(mu, e, base, List.of(m)), m.end());
                double[] g = java.util.Arrays.copyOf(f, f.length + 1);
                g[f.length] = (energy(mu, end.state()) - energy(mu, at(next, m.end()))) * per;
                return g;
            };
            x = descend(period, x, scale, false);
            x = x == null ? null : descend(both, x, fine, false);
        }
        if (x == null) {
            return null;
        }
        x[0] = (made.apply(x).start() - node) / 1e6 + lead;
        x = descend(both, x, there == null || core08.StandIn.is("no-look-ahead") ? scale : fine, true);
        double[] f = x == null ? null : both.apply(x);
        if (f == null) {
            return null;
        }
        if (there != null && far(f) > 0.1) {
            // Half a microsecond is too coarse. Starting m earlier and ending m later moves the middle of
            // the burn by m (2 lead / seconds - 1), a small part of a microsecond.
            double[] later = x.clone();
            later[6]++;
            later = descend(both, later, fine, true);
            double[] g = later == null ? null : both.apply(later);
            if (g != null && g.length == f.length) {
                double up = 0;
                double down = 0;
                for (int k = 0; k < f.length; k++) {
                    up -= f[k] * (g[k] - f[k]);
                    down += (g[k] - f[k]) * (g[k] - f[k]);
                }
                double due = up / down;
                long whole = (long) Math.floor(due);
                double part = 2 * lead / seconds - 1;
                long m = Math.round((due - whole) / part);
                if (m * 1e-6 < 0.1 * seconds) {
                    double[] y = x.clone();
                    y[6] += whole - m;
                    y[7] += 2 * m;
                    y = descend(both, y, fine, true);
                    double[] h = y == null ? null : both.apply(y);
                    if (h != null && size(h) < size(f)) {
                        x = y;
                        f = h;
                    }
                }
            }
        }
        Burn burn = made.apply(x);
        // The end of the burn is rounded to doubles, which many periods can magnify beyond the limits: which way a
        // burn rounds can only be tried. Perturb the burn by about as much as moves its end by a step or so of a
        // double, and by whole microseconds.
        java.util.Random g = new java.util.Random(1);
        double best = far(f) / weight;
        double[] centre = x;
        for (int i = 0; there != null && !core08.StandIn.is("no-look-ahead") && i < 20_000 && best > 0.3; i++) {
            double[] y = centre.clone();
            double size = step * Math.pow(10, 2 * g.nextDouble() - 0.5);
            for (int k = 1; k < 4; k++) {
                y[k] += size * g.nextGaussian();
            }
            if (g.nextInt(8) == 0) {
                y[6] += g.nextInt(21) - 10;
                y[7] += g.nextInt(3) - 1;
            }
            double[] h = both.apply(y);
            if (h != null && far(h) / weight < best && ends(h) <= 0.95) {
                best = far(h) / weight;
                f = h;
                x = y;
                burn = made.apply(y);
            }
        }
        return ends(f) <= (core08.StandIn.is("loose") ? 1e6 : 0.98) ? burn : null;
    }

    private static double energy(double mu, StateVector s) {
        double v = s.velocity().norm();
        return v * v / 2 - mu / s.position().norm();
    }

    /** The miss at the burn's end, in that part of R3's limits. */
    private static double ends(double[] f) {
        return Math.sqrt(Math.max(f[0] * f[0] + f[1] * f[1] + f[2] * f[2], f[3] * f[3] + f[4] * f[4] + f[5] * f[5]));
    }

    /** The miss of the position at the next node, in that part of the limit. */
    private static double far(double[] f) {
        return f.length < 15 ? 0 : Math.sqrt(f[6] * f[6] + f[7] * f[7] + f[8] * f[8]);
    }

    /** Damped least squares on the first six of {@code x}, or on all but the first of them. */
    private static double[] descend(Function<double[], double[]> miss, double[] from, double[] scale, boolean fixed) {
        double[] x = from;
        double[] f = miss.apply(x);
        double damping = 1e-18;
        boolean better = true;
        for (int round = 0; f != null && better && round < 100; round++) {
            double[][] jac = new double[6][f.length];
            for (int k = fixed ? 1 : 0; k < 6; k++) {
                double[] y = x.clone();
                y[k] += scale[k];
                double[] g = miss.apply(y);
                if (g == null || g.length != f.length) {
                    return null;
                }
                for (int m = 0; m < f.length; m++) {
                    jac[k][m] = g[m] - f[m];
                }
            }
            double now = size(f);
            better = false;
            for (int tries = 0; tries < 24; tries++) {
                double[] step = solve(jac, f, damping);
                double[] y = x.clone();
                for (int k = 0; k < 6; k++) {
                    y[k] -= step[k] * scale[k];
                }
                double[] g = miss.apply(y);
                if (g != null && g.length == f.length && size(g) < now) {
                    better = size(g) < 0.995 * now;
                    x = y;
                    f = g;
                    damping = Math.max(damping / 10, 1e-18);
                    break;
                }
                damping = Math.max(damping * 10, 1e-18);
            }
        }
        return f == null ? null : x;
    }

    private static double size(double[] f) {
        double s = 0;
        for (double y : f) {
            s += y * y;
        }
        return s;
    }

    /** As fractions of the limits at the end of the burn, and of a part of them at the next node. */
    private double[] residual(double mu, Propulsion e, FlightState base, Burn burn, Coast next, long ahead,
            StateVector meant, double[] x, double seconds, double weight) {
        FlightState end = burn == null ? null : state(new FlightPath(mu, e, base, List.of(burn)), burn.end());
        StateVector goal = burn == null ? null : at(next, burn.end());
        if (end == null || goal == null) {
            return null;
        }
        boolean far = ahead > burn.end();
        double[] f = new double[far ? 15 : 9];
        put(f, 0, end.state(), goal, 1);
        if (far) {
            StateVector there = at(Coast.of(new AstroState("x", burn.end(), end.state()), mu), ahead);
            if (there != null && meant != null) {
                put(f, 6, there, meant, weight);
            }
        }
        // Lightly, keep the burn at its node and its direction still: a tiny burn cannot mend a position.
        int n = f.length;
        f[n - 3] = 5e-2 * x[0] / (0.3 * seconds + 3e-4);
        f[n - 2] = 1e-2 * x[4] * Math.max(1, 0.2 / seconds);
        f[n - 1] = 1e-2 * x[5] * Math.max(1, 0.2 / seconds);
        return f;
    }

    private static void put(double[] f, int at, StateVector got, StateVector goal, double weight) {
        Vector3 dr = got.position().minus(goal.position());
        Vector3 dv = got.velocity().minus(goal.velocity());
        double lr = (0.1 + 4e-12 * goal.position().norm()) / weight;
        double lv = (2e-5 + 4e-12 * goal.velocity().norm()) / weight;
        double[] y = {dr.x() / lr, dr.y() / lr, dr.z() / lr, dv.x() / lv, dv.y() / lv, dv.z() / lv};
        System.arraycopy(y, 0, f, at, 6);
    }

    /** Damped normal equations, with columns scaled to one. */
    private static double[] solve(double[][] jac, double[] f, double damping) {
        int n = jac.length;
        double[] c = new double[n];
        for (int k = 0; k < n; k++) {
            c[k] = Math.sqrt(size(jac[k]));
            if (c[k] == 0) {
                c[k] = 1;
            }
        }
        // QR by Gram-Schmidt twice on the columns with the damping appended.
        int m = f.length + n;
        double[][] q = new double[n][m];
        double[][] r = new double[n][n];
        double root = Math.sqrt(damping);
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < f.length; i++) {
                q[k][i] = jac[k][i] / c[k];
            }
            q[k][f.length + k] = root;
            for (int pass = 0; pass < 2; pass++) {
                for (int j = 0; j < k; j++) {
                    double dot = 0;
                    for (int i = 0; i < m; i++) {
                        dot += q[j][i] * q[k][i];
                    }
                    r[j][k] += dot;
                    for (int i = 0; i < m; i++) {
                        q[k][i] -= dot * q[j][i];
                    }
                }
            }
            r[k][k] = Math.sqrt(size(q[k]));
            for (int i = 0; i < m; i++) {
                q[k][i] /= r[k][k];
            }
        }
        double[] x = new double[n];
        for (int k = n - 1; k >= 0; k--) {
            double s = 0;
            for (int i = 0; i < f.length; i++) {
                s += q[k][i] * f[i];
            }
            for (int j = k + 1; j < n; j++) {
                s -= r[k][j] * x[j];
            }
            x[k] = s / r[k][k];
        }
        for (int k = 0; k < n; k++) {
            x[k] /= c[k];
        }
        return x;
    }
}
