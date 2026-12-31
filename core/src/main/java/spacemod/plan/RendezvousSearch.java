package spacemod.plan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.LongFunction;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * The search of one rendezvous request: for each part of the departures, a grid of departure and
 * arrival instants for every number of whole turns, then a descent from the best grid points. The
 * manoeuvres are instantaneous; burns are fitted only when the caller plans a transfer.
 *
 * <p>A part longer than the shorter of the two orbits is searched in pieces of about one such
 * orbit, each a search of its own, so that every piece gets its own starting points and the grids
 * stay small.
 *
 * <p>One use per request; not thread-safe.
 */
final class RendezvousSearch {
    /** Grid instants in the time a circular orbit at the current distance takes. */
    private static final double PER_ORBIT = 36;
    /** Grid points from which each piece descends, and how far apart in grid steps. */
    private static final int STARTS = 40;
    private static final int APART = 2;
    /**
     * The fewest departures in a piece. The craft's own steps can be long beside the time in which
     * a low target passes, and when to leave depends on where the target will be.
     */
    private static final int LEAST_DEPARTURES = 8;

    // The descent: rounds of Nelder and Mead's method with steps shrinking between them.
    private static final int ROUNDS = 3;
    private static final int SHRINK = 8;
    private static final int STEPS = 60;

    // Bounds on the work of a request far outside the search range, so that every call ends (R10).
    // Requests inside it stay well below them.
    private static final int MOST_PIECES_PER_PART = 64;
    private static final int MOST_PIECES = 2_000;
    private static final int MOST_DEPARTURES = 512;
    private static final int MOST_ARRIVALS = 8_192;
    private static final int MOST_TURNS = 10_000;
    private static final long MOST_SOLUTIONS = 250_000_000L;
    /**
     * Flights or departures of more than this many periods are far outside the search range. Each
     * solution is dear there, and nothing is promised about cost, so fewer are tried.
     */
    private static final double FAR_PERIODS = 40;
    private static final long MOST_SOLUTIONS_FAR = 100_000_000L;
    private static final long MOST_CELLS = 2_000_000_000L;

    /**
     * No transfer faster than this is returned, m/s. The rounding of a velocity to a double would
     * soon alone exceed item 4's 1e-4 m/s; it is 30 times the speed of light.
     */
    private static final double FASTEST = 1e10;

    private final double mu;
    private final String body;
    private final Coast craft;
    private final Trajectory target;
    private final RendezvousRequest request;
    private final double floor;
    private final long maxFlight;
    private long solutionsLeft = MOST_SOLUTIONS;
    private long cellsLeft = MOST_CELLS;
    private long solutions;

    RendezvousSearch(double mu, Craft craft, Trajectory target, RendezvousRequest request) {
        this.mu = mu;
        this.body = craft.body();
        this.craft = Coast.of(
                new AstroState(body, craft.state().time(), craft.state().state()), mu);
        this.target = target;
        this.request = request;
        this.floor = request.lowestDistance();
        this.maxFlight = request.longestFlight();
    }

    DepartureWindows run() {
        int count = request.parts();
        long[] bounds = new long[count + 1];
        long span = request.latest() - request.earliest();
        long quotient = Long.divideUnsigned(span, count);
        long remainder = Long.remainderUnsigned(span, count);
        for (int i = 0; i <= count; i++) {
            bounds[i] = request.earliest() + quotient * i + remainder * i / count;
        }
        double far = FAR_PERIODS * shorterPeriod(request.earliest()) * 1e6;
        if (maxFlight > far || (double) request.latest() - request.earliest() > far) {
            solutionsLeft = MOST_SOLUTIONS_FAR;
        }
        int[] pieces = new int[count];
        int total = 0;
        for (int i = 0; i < count; i++) {
            double orbits = (bounds[i + 1] - bounds[i]) / (shorterPeriod(bounds[i]) * 1e6);
            int most = Math.max(1, Math.min(MOST_PIECES_PER_PART, MOST_PIECES / count));
            pieces[i] = (int) Math.max(1, Math.min(most, Math.ceil(orbits)));
            total += pieces[i];
        }

        List<DepartureWindows.Part> parts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long from = bounds[i];
            long to = bounds[i + 1];
            List<Found> found = new ArrayList<>();
            long length = (to - from) / pieces[i];
            for (int p = 0; p < pieces[i]; p++, total--) {
                long low = from + length * p;
                long high = p == pieces[i] - 1 ? to : low + length;
                search(low, high, from, to, total, found);
            }
            found.sort(Comparator.comparingDouble(Found::cost));
            Optional<Transfer> cheapest = Optional.empty();
            for (int k = 0; k < found.size() && cheapest.isEmpty(); k++) {
                cheapest = transfer(found.get(k), from, to);
            }
            parts.add(new DepartureWindows.Part(from, to, cheapest));
        }
        return new DepartureWindows(body, parts);
    }

    private StateVector craftAt(long t) {
        return craft.at(t) instanceof CoastResult.Success s ? s.state().state() : null;
    }

    /** The point to arrive at and the velocity to arrive with, or null if there is none. */
    private StateVector aimAt(long t) {
        TrajectoryResult result;
        try {
            result = target.at(t);
        } catch (IllegalArgumentException notStarted) {
            return null;
        }
        if (!(result instanceof TrajectoryResult.Success s) || !s.state().body().equals(body)) {
            return null;
        }
        StateVector state = s.state().state();
        Vector3 offset = request.offset();
        if (offset.x() == 0 && offset.y() == 0 && offset.z() == 0) {
            return state;
        }
        NodeAxes axes = NodeAxes.of(state);
        Vector3 point = axes == null ? null : state.position().plus(axes.toInertial(offset));
        return point == null || !point.isFinite() ? null : new StateVector(point, state.velocity());
    }

    /** The shorter of the two periods of circular orbits at the distances at {@code t}, s. */
    private double shorterPeriod(long t) {
        StateVector c = craftAt(t);
        StateVector g = aimAt(t);
        return Math.min(c == null ? Double.POSITIVE_INFINITY : period(c.position().norm()),
                g == null ? Double.POSITIVE_INFINITY : period(g.position().norm()));
    }

    private double period(double distance) {
        return 2 * Math.PI * Math.sqrt(distance / mu) * distance;
    }

    /** The grid step for a path at this state, µs. */
    private double step(StateVector s) {
        return period(s.position().norm()) / PER_ORBIT * 1e6;
    }

    /** Instants from {@code a} to {@code b}, both included, and the states there. */
    private record Grid(long[] times, StateVector[] states) {}

    private static Grid grid(LongFunction<StateVector> path, LongFunction<StateVector> otherwise,
            ToStep step, long a, long b, int fewest, int most) {
        double least = Math.max(1, (double) (b - a) / most);
        double longest = (double) (b - a) / fewest;
        List<Long> times = new ArrayList<>();
        List<StateVector> states = new ArrayList<>();
        for (long t = a;;) {
            StateVector s = path.apply(t);
            times.add(t);
            states.add(s);
            if (t == b) {
                break;
            }
            StateVector pace = s != null ? s : otherwise.apply(t);
            double next = pace == null ? (double) (b - a) / 64 : Math.min(longest, step.of(pace));
            long advance = (long) Math.max(least, next);
            t = b - t <= advance ? b : t + advance;
        }
        long[] out = new long[times.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = times.get(i);
        }
        return new Grid(out, states.toArray(new StateVector[0]));
    }

    private interface ToStep {
        double of(StateVector state);
    }

    /** A permitted transfer found by the search. */
    private record Found(double cost, long departure, long arrival, int turns, int branch) {}

    /**
     * Searches departures in {@code [low, high]}, a piece of the part {@code [from, to]}, and adds
     * what the descents find.
     *
     * @param pieces how many pieces are left to search, this one included
     */
    private void search(long low, long high, long from, long to, int pieces, List<Found> found) {
        long latest = high + maxFlight;
        // A branch of turns is solved as a whole, so the grids are coarsened where one would
        // overrun this piece's share of the work: only far outside the search range.
        long share = Math.min(cellsLeft, solutionsLeft) / pieces / 4;
        int mostDepartures = (int) Math.max(LEAST_DEPARTURES,
                Math.min(MOST_DEPARTURES, Math.sqrt(share) / 2));
        Grid dep = grid(this::craftAt, this::craftAt, this::step, low, high, LEAST_DEPARTURES,
                mostDepartures);
        int mostArrivals =
                (int) Math.max(64, Math.min(MOST_ARRIVALS, share / dep.times().length));
        Grid arr = grid(this::aimAt, this::craftAt, this::step, low, latest, 1, mostArrivals);
        // Arrivals must also resolve the transfer, which is about as fast as the craft.
        Grid finer = grid(this::craftAt, this::craftAt, this::step, low, latest, 1, mostArrivals);
        if (finer.times().length > arr.times().length) {
            StateVector[] aims = new StateVector[finer.times().length];
            for (int j = 0; j < aims.length; j++) {
                aims[j] = aimAt(finer.times()[j]);
            }
            arr = new Grid(finer.times(), aims);
        }
        int deps = dep.times().length;
        int arrs = arr.times().length;
        double[] rc = new double[deps];
        double[] vc = new double[deps];
        double[] rt = new double[arrs];
        double[] vt = new double[arrs];
        double nearestCraft = Double.POSITIVE_INFINITY;
        double nearestAim = Double.POSITIVE_INFINITY;
        for (int i = 0; i < deps; i++) {
            StateVector c = dep.states()[i];
            if (c != null) {
                rc[i] = c.position().norm();
                vc[i] = c.velocity().norm();
                nearestCraft = Math.min(nearestCraft, rc[i]);
            }
        }
        for (int j = 0; j < arrs; j++) {
            StateVector g = arr.states()[j];
            if (g != null) {
                rt[j] = g.position().norm();
                vt[j] = g.velocity().norm();
                nearestAim = Math.min(nearestAim, rt[j]);
            }
        }
        if (nearestCraft == Double.POSITIVE_INFINITY || nearestAim == Double.POSITIVE_INFINITY) {
            return;
        }
        int most = mostTurns(nearestCraft, nearestAim, maxFlight);
        long solutionLimit = solutions + solutionsLeft / pieces;
        long cellLimit = cellsLeft / pieces;
        long startedAt = solutions;
        long cells = 0;

        double cheapest = Double.POSITIVE_INFINITY;
        List<Seed> seeds = new ArrayList<>();
        double[][] cost = new double[deps][arrs];
        for (int k = 0; k < 1 + 2 * most; k++) {
            int n = (k + 1) / 2;
            int branch = k % 2 == 0 && n > 0 ? 1 : 0;
            if (solutions > solutionLimit || cells > cellLimit
                    || n > 0 && tooManyTurns(n, cheapest, rc, vc)) {
                break;
            }
            cells += (long) deps * arrs;
            for (int i = 0; i < deps; i++) {
                StateVector c = dep.states()[i];
                Arrays.fill(cost[i], Double.POSITIVE_INFINITY);
                if (c == null) {
                    continue;
                }
                double step = step(c);
                for (int j = 0; j < arrs; j++) {
                    long flight = arr.times()[j] - dep.times()[i];
                    if (flight <= 0 || flight > maxFlight || arr.states()[j] == null) {
                        continue;
                    }
                    if (n > 0 && (n > mostTurns(rc[i], rt[j], flight + (long) step)
                            || 0.8 * least(n, flight, step, rc[i], vc[i], rt[j], vt[j])
                                    > cheapest)) {
                        continue;
                    }
                    cost[i][j] = cost(c, arr.states()[j], flight, n, branch);
                    cheapest = Math.min(cheapest, cost[i][j]);
                }
            }
            for (int i = 0; i < deps; i++) {
                for (int j = 0; j < arrs; j++) {
                    double c = cost[i][j];
                    if (!(c <= 4 * cheapest && c < Double.POSITIVE_INFINITY)) {
                        continue;
                    }
                    // Local minima of the grid come first. The best of a part may also lie at its
                    // edge or that of a forbidden region, where its cell is no minimum.
                    seeds.add(new Seed(minimum(cost, i, j) ? c * 0.5 : c, i, j, n, branch));
                }
            }
            if (seeds.size() > 50 * STARTS) {
                seeds = spread(seeds, 4 * STARTS);
            }
        }
        solutionsLeft = Math.max(0, solutionsLeft - (solutions - startedAt));
        cellsLeft = Math.max(0, cellsLeft - cells);

        for (Seed seed : spread(seeds, STARTS)) {
            Found f = descend(seed, dep.times()[seed.i()], arr.times()[seed.j()], from, to);
            if (f != null) {
                found.add(f);
            }
        }
    }

    private record Seed(double rank, int i, int j, int turns, int branch) {}

    /** The best {@code count} seeds that are not next to one another: neighbours lead alike. */
    private static List<Seed> spread(List<Seed> seeds, int count) {
        seeds.sort(Comparator.comparingDouble(Seed::rank));
        List<Seed> used = new ArrayList<>(count);
        for (Seed s : seeds) {
            if (used.size() == count) {
                break;
            }
            boolean near = false;
            for (Seed o : used) {
                if (o.turns() == s.turns() && o.branch() == s.branch()
                        && Math.abs(o.i() - s.i()) <= APART && Math.abs(o.j() - s.j()) <= APART) {
                    near = true;
                    break;
                }
            }
            if (!near) {
                used.add(s);
            }
        }
        return used;
    }

    private static boolean minimum(double[][] cost, int i, int j) {
        for (int x = Math.max(0, i - 1); x <= Math.min(cost.length - 1, i + 1); x++) {
            for (int y = Math.max(0, j - 1); y <= Math.min(cost[x].length - 1, j + 1); y++) {
                if (cost[x][y] < cost[i][j]) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * No more turns fit: with a whole turn the arc reaches its periapsis, not below the floor, and
     * its apoapsis, not below either end, so its period is at least that of the ellipse between them.
     */
    private int mostTurns(double r1, double r2, long flight) {
        double a = (floor + Math.max(r1, r2)) / 2;
        return (int) Math.min(MOST_TURNS, flight / 1e6 / period(a));
    }

    /** The semi-major axis of an orbit of this period in seconds. */
    private double axis(double period) {
        double n = Math.max(0, period) / (2 * Math.PI);
        return Math.cbrt(mu * n * n);
    }

    /**
     * A lower limit on the cost with n whole turns. The period lies between flight/(n + 1) and
     * flight/n, which limits the speeds at both ends by the energy equation; widened by a grid step.
     */
    private double least(int n, long flight, double step, double r1, double v1, double r2,
            double v2) {
        double low = axis((flight - step) / 1e6 / (n + 1));
        double high = axis((flight + step) / 1e6 / n);
        return gap(r1, v1, low, high) + gap(r2, v2, low, high);
    }

    private double gap(double r, double v, double low, double high) {
        double slowest = Math.sqrt(Math.max(0, mu * (2 / r - 1 / low)));
        double fastest = Math.sqrt(Math.max(0, mu * (2 / r - 1 / high)));
        return Math.max(0, Math.max(slowest - v, v - fastest));
    }

    /**
     * Whether no departure can be as cheap as {@code cheapest} with {@code n} turns or more: even
     * the longest flight leaves an orbit too small, and so too slow, at the craft's distance.
     */
    private boolean tooManyTurns(int n, double cheapest, double[] rc, double[] vc) {
        if (cheapest == Double.POSITIVE_INFINITY) {
            return false;
        }
        // Twice the longest flight leaves room for the descent to move off the grid.
        double high = axis(2.0 * maxFlight / 1e6 / n);
        for (int i = 0; i < rc.length; i++) {
            if (rc[i] > 0) {
                double fastest = Math.sqrt(Math.max(0, mu * (2 / rc[i] - 1 / high)));
                if (!(0.8 * (vc[i] - fastest) > cheapest)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The cost of an instantaneous transfer, infinite if there is none that is permitted. */
    private double cost(StateVector c, StateVector g, long flight, int turns, int branch) {
        solutions++;
        Lambert.Arc arc = arc(c, g, flight, turns, branch);
        if (arc == null) {
            return Double.POSITIVE_INFINITY;
        }
        double total = arc.departureVelocity().minus(c.velocity()).norm()
                + g.velocity().minus(arc.arrivalVelocity()).norm();
        if (!(total < Double.POSITIVE_INFINITY) || lowest(c.position(), arc.departureVelocity(),
                g.position(), arc.arrivalVelocity(), turns) < floor) {
            return Double.POSITIVE_INFINITY;
        }
        return total;
    }

    /** Lambert's arc in the craft's direction of motion, or null. */
    private Lambert.Arc arc(StateVector c, StateVector g, long flight, int turns, int branch) {
        Vector3 normal = c.position().cross(c.velocity());
        if (!normal.isFinite() || normal.x() == 0 && normal.y() == 0 && normal.z() == 0) {
            return null;
        }
        Lambert.Geometry geometry = Lambert.Geometry.of(mu, c.position(), g.position(), normal);
        // In the same direction, rounding alone would decide how many whole turns the arc makes.
        if (geometry == null || geometry.i1().minus(geometry.i2()).norm() < 1e-8) {
            return null;
        }
        return geometry.arc(flight / 1e6, turns, branch);
    }

    /** The least distance from the centre between the two ends of an arc. */
    private double lowest(Vector3 r1, Vector3 v1, Vector3 r2, Vector3 v2, int turns) {
        double ends = Math.min(r1.norm(), r2.norm());
        boolean in1 = r1.dot(v1) < 0;
        boolean out2 = r2.dot(v2) > 0;
        if (turns == 0 && !(in1 && out2)) {
            // Without passing periapsis; an ellipse flown outwards then inwards never does. More
            // than half a turn that starts and ends the same way passes both apsides.
            boolean sameWay = !in1 == r2.dot(v2) >= 0;
            boolean overHalf = r1.cross(r2).dot(r1.cross(v1)) < 0;
            if (!(sameWay && overHalf)) {
                return ends;
            }
        }
        double h = r1.cross(v1).norm();
        double p = h / mu * h;
        double e = Math.sqrt(Math.max(0, 1 + (v1.dot(v1) - 2 * mu / r1.norm()) * p / mu));
        return Math.min(ends, p / (1 + e));
    }

    // The descent.

    /** One starting point's descent: a simplex over departure and arrival. */
    private final class Descent {
        final Seed seed;
        final long from;
        final long to;
        double best = Double.POSITIVE_INFINITY;
        long departure;
        long arrival;

        Descent(Seed seed, long from, long to) {
            this.seed = seed;
            this.from = from;
            this.to = to;
        }

        /** A point {departure, arrival, cost}, moved into the request's limits. */
        double[] point(double departureWanted, double arrivalWanted) {
            // Off the edge of the part, use the edge: its best is often there.
            long d = Math.max(from, Math.min(to, Math.round(departureWanted)));
            long a = Math.min(Math.round(arrivalWanted), d + maxFlight);
            return new double[] {d, a, value(d, a)};
        }

        private double value(long d, long a) {
            if (a <= d) {
                return Double.POSITIVE_INFINITY;
            }
            StateVector c = craftAt(d);
            StateVector g = aimAt(a);
            if (c == null || g == null) {
                return Double.POSITIVE_INFINITY;
            }
            double total = cost(c, g, a - d, seed.turns(), seed.branch());
            if (total < best) {
                best = total;
                departure = d;
                arrival = a;
            }
            return total;
        }

        private double[] beyond(double cx, double cy, double[] worst, double factor) {
            return point(cx + factor * (cx - worst[0]), cy + factor * (cy - worst[1]));
        }

        /** Nelder and Mead's method from the best point so far, with these first steps. */
        void run(long d, long a, double stepD, double stepA) {
            Comparator<double[]> byCost = Comparator.comparingDouble(q -> q[2]);
            double[][] p = {point(d, a), point(d + stepD > to ? d - stepD : d + stepD, a),
                    point(d, a + stepA)};
            for (int i = 0; i < STEPS; i++) {
                Arrays.sort(p, byCost);
                if (Math.abs(p[2][0] - p[0][0]) / stepD + Math.abs(p[2][1] - p[0][1]) / stepA
                        < 1e-4) {
                    break;
                }
                double cx = (p[0][0] + p[1][0]) / 2;
                double cy = (p[0][1] + p[1][1]) / 2;
                double[] x = beyond(cx, cy, p[2], 1);
                if (x[2] < p[0][2]) {
                    double[] y = beyond(cx, cy, p[2], 2);
                    p[2] = y[2] < x[2] ? y : x;
                } else if (x[2] < p[1][2]) {
                    p[2] = x;
                } else {
                    double[] y = beyond(cx, cy, p[2], x[2] < p[2][2] ? 0.5 : -0.5);
                    if (y[2] < Math.min(x[2], p[2][2])) {
                        p[2] = y;
                    } else {
                        for (int k = 1; k < 3; k++) {
                            p[k] = point((p[k][0] + p[0][0]) / 2, (p[k][1] + p[0][1]) / 2);
                        }
                    }
                }
            }
        }
    }

    private Found descend(Seed seed, long d, long a, long from, long to) {
        StateVector c = craftAt(d);
        StateVector g = aimAt(a);
        if (c == null || g == null) {
            return null;
        }
        // Each instant in steps of its own path: a low, fast target passes while a distant craft
        // hardly moves.
        double stepD = 0.6 * step(c);
        double stepA = 0.6 * Math.min(step(g), step(c));
        Descent descent = new Descent(seed, from, to);
        descent.departure = d;
        descent.arrival = a;
        for (int round = 0; round < ROUNDS; round++, stepD /= SHRINK, stepA /= SHRINK) {
            descent.run(descent.departure, descent.arrival, stepD, stepA);
        }
        return descent.best == Double.POSITIVE_INFINITY ? null : new Found(descent.best,
                descent.departure, descent.arrival, seed.turns(), seed.branch());
    }

    // What is returned.

    /**
     * The transfer for what was found, checked against items 1 to 5 of R8, or empty if it fails
     * them. A node under 0.001 m/s may get no burn (R2), which would spoil the arrival, so if just
     * one is that small, or both are and the craft does not meet the point by itself, the arrival
     * is moved a little.
     */
    private Optional<Transfer> transfer(Found f, long from, long to) {
        Optional<Transfer> plain = build(f, f.arrival());
        if (plain.isEmpty() || burns(plain.get())) {
            return plain;
        }
        for (long shift = 64; shift <= 1L << 36; shift *= 2) {
            for (long arrival : new long[] {f.arrival() - shift, f.arrival() + shift}) {
                Optional<Transfer> moved = build(f, arrival);
                if (moved.isPresent() && burns(moved.get())) {
                    return moved;
                }
            }
        }
        return Optional.empty();
    }

    /** Whether planning the transfer brings the craft where it aims. */
    private boolean burns(Transfer t) {
        double first = t.nodes().get(0).deltaV().norm();
        double second = t.nodes().get(1).deltaV().norm();
        if (first >= ManoeuvrePlanner.SMALL_NODE && second >= ManoeuvrePlanner.SMALL_NODE) {
            return true;
        }
        if (first >= ManoeuvrePlanner.SMALL_NODE || second >= ManoeuvrePlanner.SMALL_NODE) {
            return false;
        }
        // Perhaps neither gets a burn: right only if the craft's own coast meets the point.
        StateVector c = craftAt(t.arrival());
        StateVector aim = aimAt(t.arrival());
        return c != null && aim != null && meets(c.position(), c.velocity(), aim);
    }

    private static boolean meets(Vector3 position, Vector3 velocity, StateVector aim) {
        return position.minus(aim.position()).norm() <= 0.09 + 0.9e-8 * aim.position().norm()
                && velocity.minus(aim.velocity()).norm() <= 0.9e-4;
    }

    private Optional<Transfer> build(Found f, long arrival) {
        long departure = f.departure();
        if (arrival <= departure || arrival - departure > maxFlight) {
            return Optional.empty();
        }
        StateVector before = craftAt(departure);
        StateVector aim = aimAt(arrival);
        if (before == null || aim == null || NodeAxes.of(before) == null) {
            return Optional.empty();
        }
        Lambert.Arc arc = arc(before, aim, arrival - departure, f.turns(), f.branch());
        if (arc == null || !(arc.departureVelocity().norm() <= FASTEST
                && arc.arrivalVelocity().norm() <= FASTEST
                && before.velocity().norm() <= FASTEST && aim.velocity().norm() <= FASTEST)) {
            return Optional.empty();
        }
        // Applied as the planner applies them.
        ManoeuvreNode leave =
                ManoeuvreNode.between(departure, before, arc.departureVelocity());
        Vector3 after = before.velocity().plus(leave.inertial(before));
        if (!after.isFinite()) {
            return Optional.empty();
        }
        Coast coast = Coast.of(new AstroState(body, departure,
                new StateVector(before.position(), after)), mu);
        if (!(coast.at(arrival) instanceof CoastResult.Success s)) {
            return Optional.empty();
        }
        StateVector there = s.state().state();
        if (NodeAxes.of(there) == null) {
            return Optional.empty();
        }
        ManoeuvreNode arrive = ManoeuvreNode.between(arrival, there, aim.velocity());
        Vector3 end = there.velocity().plus(arrive.inertial(there));
        if (!meets(there.position(), end, aim)
                || lowest(before.position(), after, there.position(), there.velocity(), f.turns())
                        < floor * (1 - 5e-10)) {
            return Optional.empty();
        }
        return Optional.of(new Transfer(body, departure, arrival, f.turns(), List.of(leave, arrive),
                leave.deltaV().norm() + arrive.deltaV().norm()));
    }
}
