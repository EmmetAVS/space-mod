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
import spacemod.orbit.PreciseState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Finds the one finite burn that puts a craft on the path an instantaneous change of velocity would
 * have given. A burn has six useful unknowns (start, throttle, two of its direction and two of the
 * rate at which the direction turns), and position and velocity at its end are six conditions, so
 * Newton's method solves for them. Every evaluation is by {@link FlightPath}, the function that
 * also flies the plan, so prediction and flight cannot differ.
 *
 * <p>Turning is the only hold a short burn has on where it ends across its thrust, and a weak one:
 * the leverage grows with the square of the duration, so millimetres can cost tens of radians a
 * second and more propellant than R4 allows. The burn is therefore not turned to remove what
 * earlier burns left in position where R3 does not ask for it, and of two burns within R3 the one
 * that keeps R4's propellant rule is taken. Where neither does, the change is spread
 * over a longer burn at less throttle, as far as there is room, which has the leverage to move the
 * craft. The same is done where a burn within R3 would still not be on time at the next node.
 *
 * <p>One use per burn; not thread-safe.
 */
final class BurnFitter {
    /** Below the limits of R3, to leave room for an independent integration and coast. */
    private static final double POSITION = 0.08;
    private static final double VELOCITY = 1.7e-5;
    private static final double RELATIVE = 3e-12;
    /**
     * The most the last corrections move the final velocity off the intended one, m/s: for the
     * period of the orbit, and in one step for the arrival at the next node.
     */
    private static final double PERIOD_OFFSET = 1e-5;
    private static final double AIM_OFFSET = 5e-6;
    /** The change of the final velocity by which the response at the next node is measured. */
    private static final double AIM_PROBE = 1e-7;
    /**
     * The most nudged burns tried for one that is on time at the next node. Each costs a coast,
     * about as much as {@link #LEAST_STEPS} integration steps, and the steps of the burn itself:
     * {@link #NUDGE_STEPS} of them in all take about half a second, within R10's time for a node.
     */
    private static final int MOST_NUDGES = 100_000;
    /** And the most before a spread burn is tried instead: enough where rounding is all there is. */
    private static final int FEW_NUDGES = 2_000;
    /** How many times closer to being on time a spread burn must be then, unless it is on time. */
    private static final double MUCH = 10;
    private static final double NUDGE_STEPS = 6e6;
    private static final double LEAST_STEPS = 60;
    /**
     * Outside the supported range of powered flight the steps of a burn cannot be told well, so
     * far fewer nudged burns are tried there.
     */
    private static final int MOST_NUDGES_UNSUPPORTED = 5_000;
    private static final double NUDGE_STEPS_UNSUPPORTED = 1e6;
    private static final double LEAST_STEPS_UNSUPPORTED = 200;
    /** After this many, one well inside the limit there will do. */
    private static final int ENOUGH_NUDGES = 60;
    /**
     * The size of a nudge, in m/s of final velocity. Each must round differently: nudges of
     * 1e-10 m/s, about one step of a {@code double}, gave a few dozen different states in
     * thousands of tries. Smaller for a burn that has little to give.
     */
    private static final double NUDGE = 1e-8;
    private static final double LEAST_NUDGE = 1e-10;

    /** Newton's method solves with an engine this much larger, so that the throttle may pass 1. */
    private static final double ROOM = 1.5;
    private static final double LEAST_THROTTLE = 0.998;
    /** Above this the last correction, which may need more thrust, has no room. */
    private static final double MOST_THROTTLE = 0.99995;
    /**
     * A spread burn lasts this many times the time the excess position error is in the change of
     * velocity, so that removing it turns the thrust by half a radian at most: turning by
     * {@code a} over {@code T} moves the craft by about {@code a T dv / 12}. It lasts at least
     * {@link #LEAST_SPREAD} s beyond the full-throttle time.
     */
    private static final double SPREAD = 24;
    private static final double LEAST_SPREAD = 1;
    /**
     * The fastest turn, rad/s, with which powered flight surely guarantees its accuracy: CORE-06
     * R7's 10 rad/s less its margin.
     */
    private static final double FASTEST_TURN = 9.9;
    /** The latest a burn may start after its node, µs (R4). */
    private static final long LATEST_START = 1000;
    /** Longer burns are not attempted; CORE-06 guarantees its accuracy no further. */
    private static final double LONGEST_BURN = 21_600;
    /**
     * And a spread burn, whose length is free, stays the 1 % margin of CORE-06 R7 inside that: a
     * burn over it, even by the little that {@link #duration} adds, costs every later burn of the
     * plan the accuracy flag that R4 promises.
     */
    private static final double LONGEST_SPREAD = 0.985 * LONGEST_BURN;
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
    /** The intended path up to the node. */
    private final Coast coming;
    /** The intended path from the node: its state there, and a coast from that state rounded. */
    private final PreciseState wanted;
    private final Coast wantedCoast;
    private final long node;
    /** The next node, or the node itself if there is none. */
    private final long next;
    /** Size of the change of velocity, its direction and two directions across it. */
    private final double dv;
    private final Vector3 u;
    private final Vector3 e1;
    private final Vector3 e2;
    /** The longest the burn may be, round the node, without taking another's room, s. */
    private final double room;
    /** Where earlier burns left the craft off the intended path, m, as far as this one keeps it. */
    private Vector3 kept = new Vector3(0, 0, 0);
    /** And how much of that error is beyond what it keeps, m. */
    private double excess;
    private int evaluations;
    /** About how many integration steps one evaluation takes. */
    private double steps;
    /**
     * From the last {@link #newton}: what it would still add to the start, in µs, if the start did
     * not have to be a whole number.
     */
    private double startFraction;

    private BurnFitter(double mu, Propulsion engine, FlightState before, Coast coming,
            PreciseState wanted, long node, Vector3 deltaV, long next, double room) {
        this.room = room;
        this.mu = mu;
        this.engine = engine;
        this.before = before;
        this.coming = coming;
        this.wanted = wanted;
        this.wantedCoast = Coast.of(new AstroState("", node, wanted.rounded()), mu);
        this.node = node;
        this.next = next;
        this.dv = deltaV.norm();
        this.u = deltaV.scale(1 / dv);
        Vector3 other = Math.abs(u.x()) < 0.6 ? new Vector3(1, 0, 0) : new Vector3(0, 1, 0);
        this.e1 = NodeAxes.unit(u.cross(other));
        // Null, as e1 is, for a change too large to have a direction; fit() refuses it.
        this.e2 = e1 == null ? null : u.cross(e1);
        double thrust = engine.maxThrust() * ROOM;
        this.larger = thrust < Double.POSITIVE_INFINITY
                ? new Propulsion(engine.dryMass(), thrust, engine.exhaustVelocity()) : null;
    }

    /**
     * The burn that takes the craft from {@code before} to the coast through {@code wanted} at the
     * instant {@code node}, or null if none is found within the limits of R3.
     *
     * @param before the craft at or before the burn, no later than the node
     * @param coming the intended path before the node
     * @param arriving its state at the node, held precisely
     * @param deltaV the change of velocity at the node, in astronomical axes, not zero
     * @param next the time of the next node, or of this node if it is the last
     * @param room the longest burn round the node that leaves the burns before and after it
     *     their time, s
     */
    static Burn fit(double mu, Propulsion engine, FlightState before, Coast coming,
            PreciseState arriving, PreciseState wanted, long node, Vector3 deltaV, long next,
            double room) {
        BurnFitter fitter =
                new BurnFitter(mu, engine, before, coming, wanted, node, deltaV, next, room);
        return fitter.fit(arriving);
    }

    /** Whether a burn's end is close enough to the intended state there. */
    static boolean meetsLimits(StateVector actual, PreciseState intended) {
        StateVector about = intended.rounded();
        return intended.positionOff(actual.position()).norm()
                        <= POSITION + RELATIVE * about.position().norm()
                && intended.velocityOff(actual.velocity()).norm()
                        <= VELOCITY + RELATIVE * about.velocity().norm();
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

    /**
     * A burn and what it does: whether it is at its node and ends within the limits of R3, keeps
     * R4's propellant rule without turning too fast, has its accuracy guaranteed (which no burn can have if the path before it
     * lost it) and ends with the velocity of the intended period.
     */
    private record Trial(Burn burn, double[] x, long duration, double steps, boolean meets,
            boolean economical, boolean guaranteed, boolean settled) {
        boolean asRequired() {
            return meets && economical && guaranteed && settled;
        }

        /** R4's rules before the flag, and both before the period. */
        private int rank() {
            return (economical ? 4 : 0) + (guaranteed ? 2 : 0) + (settled ? 1 : 0);
        }

        /** The better of two burns that meet R3, the first if equal; null if neither does. */
        static Trial better(Trial first, Trial second) {
            if (first == null || !first.meets) {
                return second != null && second.meets ? second : null;
            }
            return second != null && second.meets && second.rank() > first.rank() ? second : first;
        }
    }

    private Burn fit(PreciseState arriving) {
        double mass = propellantFor(engine, before.propellant(), dv);
        double full = fullThrottleTime(engine, mass);
        if (larger == null || !(full > 0 && full <= LONGEST_BURN) || e1 == null
                || !(engine.dryMass() + before.propellant() - mass > 0) || tooMuchWork(full)) {
            return null;
        }
        kept = inherited(arriving, full);
        Trial turning = turning(full, full);
        if (turning != null && turning.asRequired()) {
            return onTime(turning, full);
        }
        evaluations = 0;
        Trial best = Trial.better(turning, brief(full));
        if (best == null || !best.economical()) {
            double length = spreadLength(full);
            // Then half that: a very long burn pays for gravity acting all along it.
            for (double share = 1; share >= 0.5 && length * share > full
                    && (best == null || !best.economical()); share /= 2) {
                if (tooMuchWork(length * share)) {
                    continue;
                }
                evaluations = 0;
                Trial spread = turning(full, length * share);
                // A spread burn that breaks R4 too is taken only if there is no other.
                if (best == null || spread != null && spread.economical()) {
                    best = Trial.better(spread, best);
                }
            }
        }
        return best == null ? null : onTime(best, full);
    }

    /** How long to spread the change so that it can also take {@link #excess} away, s. */
    private double spreadLength(double full) {
        return Math.min(Math.min(full + LEAST_SPREAD + SPREAD * excess / dv, room),
                LONGEST_SPREAD);
    }

    /** A burn after {@link #keepTime}, and how far off it leaves the craft at the next node. */
    private record Timed(Trial trial, double[] x, double late) {
        boolean onTime() {
            return late <= 1;
        }
    }

    /**
     * The chosen burn, nudged if it has to be to leave the craft on time at the next node.
     *
     * <p>What it leaves in position is within R3 here, but may be too much there: near the body the
     * velocity that restores the period can be more than R3 allows, and a few centimetres across
     * the path at a low periapsis turn the whole orbit, which is hundreds of metres far out. No
     * velocity makes up for that. So a burn that is not on time is replaced by one spread over
     * longer that removes all of what it inherited, if that one is.
     */
    private Burn onTime(Trial chosen, double full) {
        Timed best = timed(chosen, chosen.x(), FEW_NUDGES);
        if (!best.onTime()) {
            excess += kept.norm();
            kept = new Vector3(0, 0, 0);
            double length = spreadLength(full);
            for (double share = 1; share >= 0.5 && length * share > full && !best.onTime();
                    share /= 2) {
                if (tooMuchWork(length * share)) {
                    continue;
                }
                evaluations = 0;
                Trial spread = turning(full, length * share);
                if (spread != null && spread.meets()
                        && (spread.economical() || !chosen.economical())
                        && (spread.guaranteed() || !chosen.guaranteed())) {
                    Timed other = timed(spread, spread.x(), FEW_NUDGES);
                    // A little closer is the luck of the draw, and a longer burn draws more slowly.
                    best = other.onTime() || other.late() < best.late() / MUCH ? other : best;
                }
            }
        }
        if (!best.onTime()) {
            best = timed(best.trial(), best.x(), MOST_NUDGES);
        }
        return burn(best.x(), best.trial().duration(), 1);
    }

    private Timed timed(Trial trial, double[] from, int nudges) {
        double[] x = from.clone();
        steps = trial.steps();
        evaluations = 0;
        double late = keepTime(x, trial.duration(), trial.economical(), nudges);
        return new Timed(trial, x, late);
    }

    /**
     * What the earlier burns, and the rounding of the coast since, have left in position about
     * where this burn will end, shortened to a quarter of the limit of R3 if it is longer. A burn
     * that leaves this much needs no turn for it. Zero if a state cannot be had.
     */
    private Vector3 inherited(PreciseState arriving, double full) {
        long after = Math.round(full * 1e6 + guess(full)[0]);
        PreciseState intended = arriving.after(mu, after);
        Coast actual = Coast.of(new AstroState("", before.time(), before.state()), mu);
        if (intended == null
                || !(actual.at(node + after) instanceof CoastResult.Success s)) {
            return new Vector3(0, 0, 0);
        }
        Vector3 off = intended.positionOff(s.state().state().position());
        double most = (POSITION + RELATIVE * intended.rounded().position().norm()) / 4;
        double size = off.norm();
        if (!(size < Double.POSITIVE_INFINITY)) {
            return new Vector3(0, 0, 0);
        }
        excess = Math.max(0, size - most);
        return size > most ? off.scale(most / size) : off;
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
            Coast path = offset < 0 ? coming : wantedCoast;
            if (path.at(node + offset) instanceof CoastResult.Success s) {
                double r = s.state().state().position().norm();
                double v = s.state().state().velocity().norm();
                // The step sizes of the integrator: time scale, crossing and thrust.
                rate += Math.max(1024 * Math.sqrt(mu / r) / r,
                        Math.max(256 * v / r, Math.sqrt(128 * thrust / r)));
                counted++;
            }
        }
        steps = counted > 0 ? rate / counted * full : 0;
        return !(steps <= MOST_STEPS);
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
    private record End(Burn burn, StateVector actual, PreciseState precise, StateVector intended,
            double[] residual, double used, boolean guaranteed) {}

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
        if (!(path.at(burn.end()) instanceof FlightResult.Success s)) {
            return null;
        }
        PreciseState precise = wanted.after(mu, burn.end() - node);
        if (precise == null) {
            return null;
        }
        StateVector actual = s.state().state();
        Vector3 r = precise.positionOff(actual.position());
        Vector3 v = precise.velocityOff(actual.velocity());
        return new End(burn, actual, precise, precise.rounded(),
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
        // And a burn that only starts well after it is no burn for that node (R4, timing): a tiny
        // change far too small for what it inherits would otherwise be made hours late.
        boolean meets = end.burn().end() >= node && end.burn().start() - node <= LATEST_START
                && meetsLimits(end.actual(), end.precise());
        boolean settled = unsettled <= 1e-7 + 1e-11 * end.intended().velocity().norm();
        boolean economical = economical(end);
        return new Trial(end.burn(), x.clone(), duration, steps, meets, economical,
                end.guaranteed(), settled);
    }

    /** Whether a burn keeps R4's propellant rule, and turns slowly enough to keep the flag. */
    private boolean economical(End end) {
        return end.burn().angularVelocity().norm() <= FASTEST_TURN
                && end.used() <= propellantFor(engine, before.propellant(), 1.03 * dv + 1e-4);
    }

    /**
     * All six unknowns, for a burn of about {@code length} seconds: the full-throttle time
     * {@code full}, or longer at a throttle smaller in proportion.
     */
    private Trial turning(double full, double length) {
        double[] x = guess(full);
        long duration = duration(length * 1e6);
        x[0] *= length / full;
        x[1] = full * 1e6 / duration;
        boolean spread = length > full;
        for (int round = 0; round < 8; round++) {
            if (!newton(x, duration)) {
                return null;
            }
            // A spread burn takes the throttle that comes out.
            if (spread || x[1] <= MOST_THROTTLE
                    && (x[1] >= LEAST_THROTTLE || duration < 1000)) {
                break;
            }
            long next = duration(duration * x[1]);
            x[0] += centre(full) * (duration - next);
            x[1] *= duration / (double) next;
            duration = next;
        }
        duration = wholeStart(x, duration, full);
        if (!spread && duration != 0 && x[1] > MOST_THROTTLE) {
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
        return trial(x, duration, unsettled);
    }

    /** The residual from what Newton's method aims at: the intended path, with what is kept. */
    private double[] aimed(End end) {
        double[] f = end.residual().clone();
        f[0] -= kept.x();
        f[1] -= kept.y();
        f[2] -= kept.z();
        return f;
    }

    /** Leaves in {@code x} the best point found; false if the method cannot go on. */
    private boolean newton(double[] x, long duration) {
        double seconds = duration / 1e6;
        // Near 1, or small for a spread burn.
        double throttle = Math.min(1, x[1]);
        double[] step = {Math.max(1, Math.round(duration * 1e-3)), 1e-4 * throttle, 1e-4, 1e-4,
                1e-4 / seconds, 1e-4 / seconds};
        // Unknowns in units in which a change of 1 matters about as much for each.
        double[] unit = {duration, throttle, 1, 1, 1 / seconds, 1 / seconds};
        double best = Double.POSITIVE_INFINITY;
        double[] at = x.clone();
        for (int i = 0; i < 25; i++) {
            at[0] = Math.rint(at[0]);
            End end = evaluate(at, duration, ROOM);
            if (end == null) {
                return false;
            }
            double[] f = aimed(end);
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
                    a[q][j] = (aimed(other)[q] - f[q]) / step[j] * unit[j];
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
            double step = j == 0 ? 1e-4 * x[1] : 1e-4;
            moved[j + 1] -= step; // downwards: the throttle may be at its limit
            double[] g = offPeriod(moved, duration);
            if (g == null) {
                return null;
            }
            for (int q = 0; q < 3; q++) {
                slope[q][j] = (f[q] - g[q]) / step;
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
     * and a state of doubles is only so fine. Over long coasts what is left can grow past the
     * limit. So if the craft would miss the intended path at the next node, change throttle and
     * direction, well within the limit on velocity, by what brings it closest there.
     *
     * <p>Over coasts of years that change is finer than the state at the burn's end can show, and
     * what decides is how that state happens to round. Then try burns near the best so far, so
     * that each rounds differently and one of them rounds well. Nudge them in the directions that
     * hardly move the craft at the next node, and also along the one that does, by about what is
     * still missing: aiming leaves that much where the change it asks for is too fine to show, and
     * nudging across it alone would never take it away.
     *
     * <p>Leaves the best in {@code x}. An economical burn stays one. Returns how far off the craft
     * would be at the next node, as a part of the limit there.
     */
    private double keepTime(double[] x, long duration, boolean economical, int nudges) {
        if (next <= node) {
            return 0;
        }
        PreciseState there = wanted.after(mu, next - node);
        End end = evaluate(x, duration, 1);
        if (there == null || end == null) {
            return Double.POSITIVE_INFINITY;
        }
        double limit = POSITION + RELATIVE * there.rounded().position().norm();
        Vector3 miss = missAtNext(end, there);
        // A quarter of the limit on position there.
        if (miss == null) {
            return Double.POSITIVE_INFINITY;
        }
        if (!(miss.norm() > limit / 4)) {
            return miss.norm() / limit;
        }
        Vector3[] response = responseAtNext(x, duration, miss, there);
        if (response == null) {
            return miss.norm() / limit;
        }
        double strongest = Math.max(response[0].norm(),
                Math.max(response[1].norm(), response[2].norm()));
        // Leave alone the directions that would need a change far larger than the rest: what
        // they gain is less than a large change loses in how truly it can be applied.
        double damping = Math.max(limit / 4 / AIM_OFFSET, 1e-4 * strongest);
        double closest = miss.norm();
        double[] tried = x.clone();
        for (int round = 0; round < 4 && closest > limit / 4; round++) {
            Vector3 change = aim(response, miss, damping);
            if (change == null) {
                break;
            }
            tried = nudged(tried, change);
            End candidate = evaluate(tried, duration, 1);
            miss = candidate == null ? null : missAtNext(candidate, there);
            if (miss == null) {
                break;
            }
            if (miss.norm() < closest && acceptable(candidate, economical)) {
                closest = miss.norm();
                System.arraycopy(tried, 0, x, 0, UNKNOWNS);
            }
        }
        if (closest <= limit / 4) {
            return closest / limit;
        }

        // Two directions in (throttle, direction) across the one that moves the craft most.
        Vector3 main = response[0].norm() == strongest ? response[0]
                : response[1].norm() == strongest ? response[1] : response[2];
        Vector3 gradient = NodeAxes.unit(new Vector3(response[0].dot(main),
                response[1].dot(main), response[2].dot(main)));
        if (gradient == null) {
            return closest / limit;
        }
        Vector3 across = NodeAxes.unit(gradient.cross(Math.abs(gradient.x()) < 0.6
                ? new Vector3(1, 0, 0) : new Vector3(0, 1, 0)));
        Vector3 third = gradient.cross(across);
        double size = Math.max(LEAST_NUDGE, Math.min(NUDGE, dv / 10));
        int most = supported()
                ? (int) Math.min(MOST_NUDGES, NUDGE_STEPS / (LEAST_STEPS + steps))
                : (int) Math.min(MOST_NUDGES_UNSUPPORTED,
                        NUDGE_STEPS_UNSUPPORTED / Math.max(LEAST_STEPS_UNSUPPORTED, steps));
        most = Math.min(most, nudges);
        for (int k = 1; k <= most && closest > limit / 4
                && !(k > ENOUGH_NUDGES && closest < 0.75 * limit); k++) {
            // The search has its own budget: each nudge is one evaluation.
            evaluations = 0;
            // Spread evenly over the cube, and the same every time.
            double first = k * 0.8191725133961645 % 1 - 0.5;
            double second = k * 0.6710436067037893 % 1 - 0.5;
            double towards = k * 0.5497004779019703 % 1 - 0.5;
            // Up to twice the miss and the limit, either way.
            double along = towards * 4 * (closest + limit) / strongest;
            tried = nudged(x, across.scale(first * size).plus(third.scale(second * size))
                    .plus(gradient.scale(along)));
            End candidate = evaluate(tried, duration, 1);
            miss = candidate == null ? null : missAtNext(candidate, there);
            if (miss != null && miss.norm() < closest && acceptable(candidate, economical)) {
                closest = miss.norm();
                System.arraycopy(tried, 0, x, 0, UNKNOWNS);
            }
        }
        return closest / limit;
    }

    /**
     * Whether the engine, the masses and the path at the node are within what CORE-06 R7 gives
     * for dry mass, mass ratio, exhaust velocity, acceleration and time scale.
     */
    private boolean supported() {
        double dry = engine.dryMass();
        double mass = dry + before.propellant();
        double burnt = mass * Math.exp(-dv / engine.exhaustVelocity());
        double r = wanted.rounded().position().norm();
        return dry >= 1 && dry <= 1e9 && mass / dry <= 100
                && engine.exhaustVelocity() >= 100 && engine.exhaustVelocity() <= 1e5
                && engine.maxThrust() / burnt <= 200 && r * Math.sqrt(r / mu) >= 100;
    }

    /**
     * {@code x} with its throttle and direction changed, {@code change} being in m/s of final
     * velocity.
     */
    private double[] nudged(double[] x, Vector3 change) {
        double[] to = x.clone();
        // A tiny burn has less to give up than the change may ask: keep some throttle.
        to[1] = Math.max(to[1] / 2, Math.min(1, to[1] + change.x() / dv * x[1]));
        to[2] += change.y() / dv;
        to[3] += change.z() / dv;
        return to;
    }

    private boolean acceptable(End end, boolean economical) {
        return end.burn().end() >= node && meetsLimits(end.actual(), end.precise())
                && (!economical || economical(end));
    }

    /**
     * From {@code there}, the intended state at the next node, to where the craft would be then
     * after this burn; null if it has no state.
     */
    private Vector3 missAtNext(End end, PreciseState there) {
        Coast coast = Coast.of(new AstroState("", end.burn().end(), end.actual()), mu);
        return coast.at(next) instanceof CoastResult.Success s
                ? there.positionOff(s.state().state().position()) : null;
    }

    /**
     * How the miss at the next node responds to throttle and the two directions across, for a
     * change of each that moves the final velocity by about 1 m/s; null if it cannot be had. The
     * burn's end moves with them too, and over a long coast that counts.
     */
    private Vector3[] responseAtNext(double[] x, long duration, Vector3 miss, PreciseState there) {
        Vector3[] response = new Vector3[3];
        for (int j = 0; j < 3; j++) {
            // A burn of less than the probe cannot be throttled or turned by that much.
            double step = j == 0 ? Math.min(AIM_PROBE / dv, 0.5) * x[1]
                    : Math.min(AIM_PROBE / dv, 0.5);
            double[] moved = x.clone();
            moved[j + 1] -= step; // downwards: the throttle may be at its limit
            End end = evaluate(moved, duration, 1);
            Vector3 other = end == null ? null : missAtNext(end, there);
            if (other == null) {
                return null;
            }
            // For a change of the final velocity by 1 m/s.
            response[j] = miss.minus(other).scale(1 / (j == 0 ? step / x[1] * dv : step * dv));
        }
        return response;
    }

    /**
     * The change of throttle and direction, in m/s of final velocity, that takes {@code miss} away
     * as far as a small change can: damped least squares, so that directions which move the craft
     * at the next node by much less than {@code damping} metres for each m/s are left alone. Null
     * if there is none.
     */
    private static Vector3 aim(Vector3[] response, Vector3 miss, double damping) {
        // Too large a change comes from directions that hardly matter: damp harder.
        for (int i = 0; i < 40; i++, damping *= 4) {
            // Orthogonalisation of the response with the damping below it. The normal equations
            // would lose the weak directions, which differ from the strong one a millionfold.
            double[][] q = new double[3][6];
            double[][] upper = new double[3][3];
            double[] along = new double[3];
            double[] rest = {-miss.x(), -miss.y(), -miss.z(), 0, 0, 0};
            for (int j = 0; j < 3; j++) {
                q[j][0] = response[j].x();
                q[j][1] = response[j].y();
                q[j][2] = response[j].z();
                q[j][3 + j] = damping;
                for (int k = 0; k < j; k++) {
                    upper[k][j] = take(q[j], q[k]);
                }
                upper[j][j] = Math.sqrt(dot(q[j], q[j]));
                if (!(upper[j][j] > 0)) {
                    return null;
                }
                for (int n = 0; n < 6; n++) {
                    q[j][n] /= upper[j][j];
                }
                along[j] = take(rest, q[j]);
            }
            double[] d = new double[3];
            for (int j = 2; j >= 0; j--) {
                double sum = along[j];
                for (int k = j + 1; k < 3; k++) {
                    sum -= upper[j][k] * d[k];
                }
                d[j] = sum / upper[j][j];
            }
            Vector3 change = new Vector3(d[0], d[1], d[2]);
            if (change.norm() <= AIM_OFFSET) {
                return change;
            }
        }
        return null;
    }

    private static double dot(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }

    /** Takes from {@code a} its part along the unit vector {@code along}, and returns that part. */
    private static double take(double[] a, double[] along) {
        double part = dot(a, along);
        for (int i = 0; i < a.length; i++) {
            a[i] -= part * along[i];
        }
        return part;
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
