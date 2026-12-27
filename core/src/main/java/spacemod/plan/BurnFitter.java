package spacemod.plan;

import java.util.List;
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

/**
 * Finds the one finite burn that puts a craft on the path an instantaneous change of velocity would
 * have given. A burn has six useful unknowns (start, throttle, two of its direction and two of the
 * rate at which the direction turns), and position and velocity at its end are six conditions, so
 * Newton's method solves for them. Every evaluation is by {@link FlightPath}, the function that
 * also flies the plan, so prediction and flight cannot differ.
 *
 * <p>One use per burn; not thread-safe.
 */
final class BurnFitter {
    /** Below the limits of R3, to leave room for the rounding of the intended path itself. */
    private static final double POSITION = 0.08;
    private static final double VELOCITY = 1.7e-5;
    private static final double RELATIVE = 3e-12;
    /** The most the last corrections move the final velocity off the intended one, m/s. */
    private static final double PERIOD_OFFSET = 1e-5;
    private static final double TRACK_OFFSET = 5e-6;
    private static final int LAST_BIT_TRIES = 90;

    /** Newton's method solves with an engine this much larger, so that the throttle may pass 1. */
    private static final double ROOM = 1.5;
    private static final double LEAST_THROTTLE = 0.998;
    /** Above this the last correction, which may need more thrust, has no room. */
    private static final double MOST_THROTTLE = 0.99995;
    /** Longer burns are not attempted; CORE-06 guarantees its accuracy no further. */
    private static final double LONGEST_BURN = 21_600;
    /**
     * Bounds on the work for one burn, so that any input returns in time (R10): integration steps
     * of one evaluation (a burn in the supported range takes about a thousand) and evaluations.
     */
    private static final double MOST_STEPS = 100_000;
    private static final int MOST_EVALUATIONS = 600;

    private final double mu;
    private final Propulsion engine;
    private final Propulsion larger;
    private final FlightState before;
    /** The intended path up to the node, and from it. */
    private final Coast coming;
    private final Coast wanted;
    private final long node;
    /** The next node, or the node itself if there is none. */
    private final long next;
    /** Size of the change of velocity, its direction and two directions across it. */
    private final double dv;
    private final Vector3 u;
    private final Vector3 e1;
    private final Vector3 e2;
    private int evaluations;
    /**
     * From the last {@link #newton}: what it would still add to the start, in µs, if the start did
     * not have to be a whole number.
     */
    private double startFraction;

    private BurnFitter(double mu, Propulsion engine, FlightState before, Coast coming, Coast wanted,
            Vector3 deltaV, long next) {
        this.mu = mu;
        this.engine = engine;
        this.before = before;
        this.coming = coming;
        this.wanted = wanted;
        this.node = wanted.anchor().t();
        this.next = next;
        this.dv = deltaV.norm();
        this.u = deltaV.scale(1 / dv);
        Vector3 other = Math.abs(u.x()) < 0.6 ? new Vector3(1, 0, 0) : new Vector3(0, 1, 0);
        this.e1 = NodeAxes.unit(u.cross(other));
        this.e2 = u.cross(e1);
        double thrust = engine.maxThrust() * ROOM;
        this.larger = thrust < Double.POSITIVE_INFINITY
                ? new Propulsion(engine.dryMass(), thrust, engine.exhaustVelocity()) : null;
    }

    /**
     * The burn that takes the craft from {@code before} to the path {@code wanted}, whose anchor is
     * the node, or null if none is found within the limits of R3.
     *
     * @param before the craft at or before the burn, no later than the node
     * @param coming the intended path before the node
     * @param deltaV the change of velocity at the node, in astronomical axes, not zero
     * @param next the time of the next node, or of this node if it is the last
     */
    static Burn fit(double mu, Propulsion engine, FlightState before, Coast coming, Coast wanted,
            Vector3 deltaV, long next) {
        BurnFitter fitter = new BurnFitter(mu, engine, before, coming, wanted, deltaV, next);
        return fitter.fit();
    }

    /** Whether a burn's end is close enough to the intended state there. */
    static boolean meetsLimits(StateVector actual, StateVector intended) {
        return actual.position().minus(intended.position()).norm()
                        <= POSITION + RELATIVE * intended.position().norm()
                && actual.velocity().minus(intended.velocity()).norm()
                        <= VELOCITY + RELATIVE * intended.velocity().norm();
    }

    /** The mass of propellant the rocket equation needs for {@code deltaV}, kg. */
    static double propellantFor(Propulsion engine, double propellant, double deltaV) {
        return (engine.dryMass() + propellant)
                * -Math.expm1(-deltaV / engine.exhaustVelocity());
    }

    /** How long the engine takes at full throttle to use {@code mass} kg, in seconds. */
    static double fullThrottleTime(Propulsion engine, double mass) {
        return mass / (engine.maxThrust() / engine.exhaustVelocity());
    }

    /** A burn and what it does. */
    private record Trial(Burn burn, boolean meets, boolean asRequired) {}

    private Burn fit() {
        double mass = propellantFor(engine, before.propellant(), dv);
        double full = fullThrottleTime(engine, mass);
        if (larger == null || !(full > 0 && full <= LONGEST_BURN) || e1 == null
                || !(engine.dryMass() + before.propellant() - mass > 0) || tooMuchWork(full)) {
            return null;
        }
        Trial turning = turning(full);
        if (turning != null && turning.asRequired()) {
            return turning.burn();
        }
        evaluations = 0;
        Trial brief = brief(full);
        if (brief != null && brief.asRequired()) {
            return brief.burn();
        }
        if (turning != null && turning.meets()) {
            return turning.burn();
        }
        return brief != null && brief.meets() ? brief.burn() : null;
    }

    /**
     * Whether one evaluation of a burn of about {@code full} seconds round the node would take too
     * many integration steps: a long burn deep inside a body, for example.
     */
    private boolean tooMuchWork(double full) {
        double mass = engine.dryMass() + before.propellant();
        double thrust = engine.maxThrust() / (mass * Math.exp(-dv / engine.exhaustVelocity()));
        double micros = (full + 1) * 1e6;
        int samples = 64;
        double rate = 0;
        int counted = 0;
        for (int i = 0; i < samples; i++) {
            long offset = Math.round(micros * ((i + 0.5) / (samples / 2.0) - 1));
            Coast path = offset < 0 ? coming : wanted;
            if (path.at(node + offset) instanceof CoastResult.Success s) {
                double r = s.state().state().position().norm();
                double v = s.state().state().velocity().norm();
                // The step sizes of the integrator: time scale, crossing and thrust.
                rate += Math.max(1024 * Math.sqrt(mu / r) / r,
                        Math.max(256 * v / r, Math.sqrt(128 * thrust / r)));
                counted++;
            }
        }
        return counted > 0 && !(rate / counted * full <= MOST_STEPS);
    }

    // The unknowns x: 0 start in µs after the node, 1 throttle, 2 and 3 the direction
    // u + x2 e1 + x3 e2, 4 and 5 the turn rate x4 e1 + x5 e2 in rad/s.

    private static final int UNKNOWNS = 6;

    /** Start and first duration: from rest in empty space they would give the right end point. */
    private double[] guess(double full) {
        double ratio = dv / engine.exhaustVelocity();
        double m0 = engine.dryMass() + before.propellant();
        // The burn covers ve (T − (m1/ṁ) ratio) from rest; an instantaneous change at time s
        // before its end covers dv s. The first is (m0/ṁ) ve (1 − e^−ratio − ratio e^−ratio).
        double s = m0 / (engine.maxThrust() / engine.exhaustVelocity())
                * (-Math.expm1(-ratio) - ratio * Math.exp(-ratio)) / ratio;
        double[] x = new double[UNKNOWNS];
        x[0] = -(full - s) * 1e6;
        return x;
    }

    /** Slightly longer than needed, so that the throttle has room to correct for whole µs. */
    private static long duration(double micros) {
        return (long) Math.ceil(micros * 1.0002) + 1;
    }

    private Burn burn(double[] x, long duration, double room) {
        Vector3 direction = u.plus(e1.scale(x[2])).plus(e2.scale(x[3]));
        Vector3 turn = e1.scale(x[4]).plus(e2.scale(x[5]));
        Vector3 unit = NodeAxes.unit(direction);
        if (unit == null || !turn.isFinite()) {
            return null;
        }
        long start = node + Math.round(x[0]);
        return new Burn(start, start + duration, x[1] / room, unit, turn);
    }

    /** The end of a burn: its residual against the intended path and what it took. */
    private record End(Burn burn, StateVector actual, StateVector intended, double[] residual,
            double used, boolean guaranteed) {}

    private End evaluate(double[] x, long duration, double room) {
        long offset = Math.round(x[0]);
        if (!(x[1] > 1e-9 && x[1] <= room) || offset < before.time() - node
                || offset > 4 * duration || node + offset > Long.MAX_VALUE - duration
                || ++evaluations > MOST_EVALUATIONS) {
            return null;
        }
        Burn burn = burn(x, duration, room);
        if (burn == null) {
            return null;
        }
        FlightPath path = new FlightPath(mu, room == 1 ? engine : larger, before, List.of(burn));
        if (!(path.at(burn.end()) instanceof FlightResult.Success s)
                || !(wanted.at(burn.end()) instanceof CoastResult.Success w)) {
            return null;
        }
        StateVector actual = s.state().state();
        StateVector intended = w.state().state();
        Vector3 r = actual.position().minus(intended.position());
        Vector3 v = actual.velocity().minus(intended.velocity());
        return new End(burn, actual, intended,
                new double[] {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()},
                before.propellant() - s.state().propellant(), s.accuracyGuaranteed());
    }

    /** What the burn with throttle of the real engine does. */
    private Trial trial(double[] x, long duration, double unsettled) {
        End end = evaluate(x, duration, 1);
        if (end == null) {
            return null;
        }
        // Before the node the intended path has not had its change of velocity yet.
        boolean meets = end.burn().end() >= node && meetsLimits(end.actual(), end.intended());
        boolean settled = unsettled <= 1e-7 + 1e-11 * end.intended().velocity().norm();
        boolean asRequired = meets && settled && end.guaranteed()
                && end.burn().start() - node <= 1000
                && end.used() <= propellantFor(engine, before.propellant(), 1.03 * dv + 1e-4);
        return new Trial(end.burn(), meets, asRequired);
    }

    /** All six unknowns, for burns long enough to move the craft. */
    private Trial turning(double full) {
        double[] x = guess(full);
        long duration = duration(full * 1e6);
        x[1] = full * 1e6 / duration;
        for (int round = 0; round < 8; round++) {
            if (!newton(x, duration)) {
                return null;
            }
            if (x[1] <= MOST_THROTTLE && (x[1] >= LEAST_THROTTLE || duration < 1000)) {
                break;
            }
            long next = duration(duration * x[1]);
            x[0] += centre(full) * (duration - next);
            x[1] *= duration / (double) next;
            duration = next;
        }
        duration = wholeStart(x, duration, full);
        if (duration != 0 && x[1] > MOST_THROTTLE) {
            long longer = duration(duration * x[1]);
            x[0] += centre(full) * (duration - longer);
            x[1] *= duration / (double) longer;
            duration = longer;
            if (!newton(x, duration)) {
                return null;
            }
        }
        if (duration == 0) {
            return null;
        }
        x[0] = Math.rint(x[0]);
        double unsettled = settle(x, duration);
        keepTime(x, duration);
        return trial(x, duration, unsettled);
    }

    /** Where in a burn the instant lies at which an instantaneous change does the same. */
    private double centre(double full) {
        return -guess(full)[0] / (full * 1e6);
    }

    /**
     * Makes the start of the solution in {@code x} close to a whole microsecond, and returns its
     * duration, or 0 if Newton's method fails. Rounding the start otherwise leaves up to {@code dv}
     * times half a microsecond in position. A longer burn with less throttle has its centre at the
     * same instant if it starts a part of the extra time earlier, and that part is not quite half.
     */
    private long wholeStart(double[] x, long duration, double full) {
        double exact = x[0] + startFraction;
        double part = centre(full);
        for (int round = 0; round < 3 && dv * Math.abs(exact - Math.rint(exact)) > 100; round++) {
            double least = duration < 1000 ? 0.5 : LEAST_THROTTLE;
            double off = Math.abs(exact - Math.rint(exact));
            int longer = 0;
            for (int extra = 1; extra <= 64 && x[1] * duration / (duration + extra) >= least;
                    extra++) {
                double start = exact - part * extra;
                if (Math.abs(start - Math.rint(start)) < off) {
                    off = Math.abs(start - Math.rint(start));
                    longer = extra;
                }
            }
            if (longer == 0) {
                break;
            }
            x[0] = exact - part * longer;
            x[1] *= duration / (double) (duration + longer);
            duration += longer;
            if (!newton(x, duration)) {
                return 0;
            }
            // Under gravity the part differs from that in empty space: take what it turned out to be.
            double reached = x[0] + startFraction;
            double measured = (exact - reached) / longer;
            part = measured > 0 && measured < 1 ? measured : part;
            exact = reached;
        }
        return duration;
    }

    /**
     * Throttle and direction only, for the velocity: right for burns too short to move the craft,
     * whose position no choice of the other unknowns can change.
     */
    private Trial brief(double full) {
        double[] x = guess(full);
        long duration = duration(full * 1e6);
        x[1] = full * 1e6 / duration;
        x[0] = Math.rint(x[0]);
        // The change of the final speed for a relative change of the throttle: what is burnt last
        // moves the least mass.
        double gain = engine.exhaustVelocity() * Math.expm1(dv / engine.exhaustVelocity());
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 4; i++) {
                End end = evaluate(x, duration, ROOM);
                if (end == null) {
                    return null;
                }
                double[] f = end.residual();
                Vector3 off = new Vector3(f[3], f[4], f[5]);
                x[1] -= off.dot(u) / gain * x[1];
                x[2] -= off.dot(e1) / dv;
                x[3] -= off.dot(e2) / dv;
            }
            if (x[1] <= MOST_THROTTLE) {
                break;
            }
            long next = duration(duration * x[1]);
            x[0] = Math.rint(x[0] + centre(full) * (duration - next));
            x[1] *= duration / (double) next;
            duration = next;
        }
        // What an earlier burn left in position cannot be undone here; keep it from growing.
        double unsettled = settle(x, duration);
        keepTime(x, duration);
        return trial(x, duration, unsettled);
    }

    /** Leaves in {@code x} the best point found; false if the method cannot go on. */
    private boolean newton(double[] x, long duration) {
        double seconds = duration / 1e6;
        double[] step = {Math.max(1, Math.round(duration * 1e-3)), 1e-4, 1e-4, 1e-4,
                1e-4 / seconds, 1e-4 / seconds};
        // Unknowns in units in which a change of 1 matters about as much for each.
        double[] unit = {duration, 1, 1, 1, 1 / seconds, 1 / seconds};
        double best = Double.POSITIVE_INFINITY;
        double[] at = x.clone();
        for (int i = 0; i < 25; i++) {
            at[0] = Math.rint(at[0]);
            End end = evaluate(at, duration, ROOM);
            if (end == null) {
                return false;
            }
            double[] f = end.residual();
            double size = norm(f, 0) / seconds + norm(f, 3);
            boolean better = size < best;
            if (better) {
                System.arraycopy(at, 0, x, 0, UNKNOWNS);
            }
            boolean stalled = i > 2 && size > best * 0.5;
            if (stalled && !better) {
                return size < 1e-3 * dv + 1e-4;
            }
            best = Math.min(best, size);
            double[][] a = new double[UNKNOWNS][UNKNOWNS + 1];
            for (int j = 0; j < UNKNOWNS; j++) {
                double[] moved = at.clone();
                moved[j] += step[j];
                End other = evaluate(moved, duration, ROOM);
                if (other == null) {
                    return false;
                }
                for (int q = 0; q < UNKNOWNS; q++) {
                    a[q][j] = (other.residual()[q] - f[q]) / step[j] * unit[j];
                }
            }
            for (int q = 0; q < UNKNOWNS; q++) {
                a[q][UNKNOWNS] = -f[q];
                if (q < 3) {
                    // Position in m/s as well, over the burn's duration.
                    for (int j = 0; j <= UNKNOWNS; j++) {
                        a[q][j] /= seconds;
                    }
                }
            }
            double[] d = solve(a);
            if (d == null) {
                return false;
            }
            if (better) {
                double fraction = d[0] * unit[0];
                startFraction = Math.abs(fraction) <= 1 ? fraction : 0;
            }
            double shorten = Math.max(1, Math.abs(d[0]) / 0.3);
            for (int j = 1; j < UNKNOWNS; j++) {
                shorten = Math.max(shorten, Math.abs(d[j]) / 0.5);
            }
            if (stalled) {
                return size < 1e-3 * dv + 1e-4;
            }
            for (int j = 0; j < UNKNOWNS; j++) {
                at[j] += d[j] * unit[j] / shorten;
            }
        }
        return true;
    }

    /**
     * The start is a whole microsecond, which leaves a little in position. Leave that, and choose the velocity that gives the orbit the intended period, so
     * that the error does not grow with every orbit: throttle and direction only. Their effect is
     * measured, because the craft gets lighter as it burns and the response is not proportional to
     * {@code dv}. Returns how far from that velocity it ends, m/s.
     */
    private double settle(double[] x, long duration) {
        double[] f = offPeriod(x, duration);
        if (f == null) {
            return Double.POSITIVE_INFINITY;
        }
        double[][] slope = response(x, duration, f);
        if (slope == null) {
            return norm(f, 0);
        }
        for (int i = 0; i < 10; i++) {
            double[] next = corrected(x, slope, f);
            if (next == null) {
                break;
            }
            double[] g = offPeriod(next, duration);
            // Until rounding stops it.
            if (g == null || norm(g, 0) >= norm(f, 0)) {
                break;
            }
            System.arraycopy(next, 0, x, 0, UNKNOWNS);
            f = g;
        }
        return norm(f, 0);
    }

    /** How the velocity at the end responds to throttle and direction; null if it cannot be had. */
    private double[][] response(double[] x, long duration, double[] f) {
        double[][] slope = new double[3][3];
        for (int j = 0; j < 3; j++) {
            double[] moved = x.clone();
            moved[j + 1] -= 1e-4; // downwards: the throttle may be at its limit
            double[] g = offPeriod(moved, duration);
            if (g == null) {
                return null;
            }
            for (int q = 0; q < 3; q++) {
                slope[q][j] = (f[q] - g[q]) / 1e-4;
            }
        }
        return slope;
    }

    /** {@code x} with throttle and direction changed to take {@code off} from the velocity. */
    private static double[] corrected(double[] x, double[][] slope, double[] off) {
        double[][] a = new double[3][4];
        for (int q = 0; q < 3; q++) {
            System.arraycopy(slope[q], 0, a[q], 0, 3);
            a[q][3] = -off[q];
        }
        double[] d = solve(a);
        if (d == null) {
            return null;
        }
        double[] next = x.clone();
        for (int j = 0; j < 3; j++) {
            next[j + 1] += d[j];
        }
        next[1] = Math.min(1, next[1]);
        return next;
    }

    /**
     * Velocity at the end less the one wanted from the position reached: the intended one, with
     * the speed changed so that the orbit has the intended energy, as far as the limit on velocity
     * allows.
     */
    private double[] offPeriod(double[] x, long duration) {
        End end = evaluate(x, duration, 1);
        if (end == null) {
            return null;
        }
        double[] f = end.residual();
        Vector3 r = end.intended().position();
        Vector3 v = end.intended().velocity();
        double distance = r.norm();
        double speed = v.norm();
        double energy = -mu / (distance * distance * distance)
                * r.dot(new Vector3(f[0], f[1], f[2])) / speed;
        double along = Math.max(-PERIOD_OFFSET, Math.min(PERIOD_OFFSET, energy));
        Vector3 off = new Vector3(f[3], f[4], f[5]).minus(v.scale(along / speed));
        return new double[] {off.x(), off.y(), off.z()};
    }

    /**
     * A burn too short to move the craft cannot undo what the burns before have left in position,
     * and the velocity cannot be stored more finely than about one part in 10¹⁶. Over coasts of
     * many orbits, as about the Sun, what is left can grow along the track past the limit. If the
     * craft would miss the intended path at the next node, change the final speed, well within the
     * limit on velocity, by what brings it closest there.
     */
    private void keepTime(double[] x, long duration) {
        if (next <= node) {
            return;
        }
        End end = evaluate(x, duration, 1);
        if (end == null || !(wanted.at(next) instanceof CoastResult.Success there)) {
            return;
        }
        Vector3 point = there.state().state().position();
        long from = end.burn().end();
        Vector3 reached = end.actual().position();
        Vector3 velocity = end.actual().velocity();
        Vector3 miss = missAtNext(from, reached, velocity, point);
        // A quarter of the limit on position there.
        if (miss == null || !(miss.norm() > (POSITION + RELATIVE * point.norm()) / 4)) {
            return;
        }
        double probe = 1e-6;
        Vector3 ahead = NodeAxes.unit(end.intended().velocity());
        Vector3 moved = missAtNext(from, reached, velocity.plus(ahead.scale(probe)), point);
        double[] off = offPeriod(x, duration);
        double[][] slope = off == null ? null : response(x, duration, off);
        if (moved == null || slope == null) {
            return;
        }
        Vector3 along = moved.minus(miss).scale(1 / probe);
        double change = Math.max(-TRACK_OFFSET,
                Math.min(TRACK_OFFSET, -miss.dot(along) / along.dot(along)));
        // The change is too fine for the velocity to show it: apply it through the response, and
        // judge it by the miss.
        double[] next = Double.isFinite(change)
                ? corrected(x, slope, new double[] {-change * ahead.x(), -change * ahead.y(),
                        -change * ahead.z()}) : null;
        double closest = miss.norm();
        Vector3 better = next == null ? null : missIfWithinLimits(next, duration, point);
        if (better != null && better.norm() < closest) {
            System.arraycopy(next, 0, x, 0, UNKNOWNS);
            closest = better.norm();
        }
        lastBits(x, duration, point, closest);
    }

    /** The miss at the next node of this solution, or null if it has none or breaks the limits. */
    private Vector3 missIfWithinLimits(double[] x, long duration, Vector3 point) {
        End end = evaluate(x, duration, 1);
        return end == null || !meetsLimits(end.actual(), end.intended()) ? null
                : missAtNext(end.burn().end(), end.actual().position(), end.actual().velocity(),
                        point);
    }

    /**
     * Over very long coasts the last bit of the velocity decides, which no solving can steer. Try
     * solutions that differ by parts in 10¹⁶, which round differently, and keep the one that comes
     * closest at the next node.
     */
    private void lastBits(double[] x, long duration, Vector3 point, double missed) {
        double wanted = (POSITION + RELATIVE * point.norm()) / 4;
        double[] base = x.clone();
        double closest = missed;
        for (int k = 1; k <= LAST_BIT_TRIES && closest > wanted; k++) {
            double[] tried = base.clone();
            // Alternately throttle down and the two directions across, by less than the last bit
            // of the velocity: only the roundings on the way change.
            double change = (k + 2) / 3 * 0x1p-56;
            tried[1 + k % 3] -= k % 3 == 0 ? change * tried[1] : change;
            Vector3 miss = missIfWithinLimits(tried, duration, point);
            if (miss != null && miss.norm() < closest) {
                closest = miss.norm();
                System.arraycopy(tried, 0, x, 0, UNKNOWNS);
            }
        }
    }

    /** How far from {@code point} the coast from this state is at the next node, or null. */
    private Vector3 missAtNext(long time, Vector3 position, Vector3 velocity, Vector3 point) {
        Coast coast = Coast.of(new AstroState("", time, new StateVector(position, velocity)), mu);
        return coast.at(next) instanceof CoastResult.Success s
                ? s.state().state().position().minus(point) : null;
    }

    /** Gauss and Jordan's elimination of an augmented matrix; null if it is singular. */
    private static double[] solve(double[][] a) {
        int n = a.length;
        for (int c = 0; c < n; c++) {
            int pivot = c;
            for (int r = c + 1; r < n; r++) {
                if (Math.abs(a[r][c]) > Math.abs(a[pivot][c])) {
                    pivot = r;
                }
            }
            if (!(Math.abs(a[pivot][c]) > 0)) {
                return null;
            }
            double[] swapped = a[c];
            a[c] = a[pivot];
            a[pivot] = swapped;
            for (int r = 0; r < n; r++) {
                if (r != c) {
                    double m = a[r][c] / a[c][c];
                    for (int q = c; q <= n; q++) {
                        a[r][q] -= m * a[c][q];
                    }
                }
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = a[i][n] / a[i][i];
            if (!Double.isFinite(x[i])) {
                return null;
            }
        }
        return x;
    }

    private static double norm(double[] f, int from) {
        return new Vector3(f[from], f[from + 1], f[from + 2]).norm();
    }
}
