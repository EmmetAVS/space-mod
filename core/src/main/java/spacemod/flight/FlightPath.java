package spacemod.flight;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import spacemod.flight.BurnIntegrator.Sample;
import spacemod.flight.BurnIntegrator.Stopped;
import spacemod.orbit.MicrosecondPropagation;
import spacemod.orbit.PreparedCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Where a craft is at any universe time, given a known starting state and a list of burns about
 * one central body. The same object answers for actual flight and for prediction: {@link #at}
 * depends only on the constructor arguments and the time asked for.
 *
 * <p>The path is evaluated interval by interval between <em>boundaries</em>: the anchor's time and
 * every burn's start and end. Each interval starts from the doubles that {@link #at} returns for
 * its starting boundary, so a path re-anchored at a boundary continues bit for bit. If the tank runs
 * dry inside a burn, the rest of that interval is a coast from the doubles that {@link #at} returns
 * at {@link #propellantExhaustedAt}, so it starts a new arc too (CORE-14 CR-1). A coast about a
 * body is the {@link PreparedCoast} from its start, the same function that flies a coasting craft,
 * accurate for any length (CORE-14 R5); burns are integrated numerically. Both are evaluated at the
 * exact duration, not at its nearest {@code double} (CORE-11 R5.2).
 *
 * <p>Thread-safe. See {@code docs/powered-flight.md}.
 */
public final class FlightPath {
    private static final long MAX_BURN_MICROS = 21_600L * 1_000_000L;
    private static final long MAX_LINEAR_COAST_MICROS = 30L * 86_400L * 1_000_000L;

    private final double mu;
    private final Propulsion propulsion;
    private final FlightState anchor;
    /** Ascending, distinct; {@code boundaries[0]} is the anchor's time. */
    private final long[] boundaries;
    /** The burn covering interval {@code i}, or null for a coast. */
    private final Burn[] burnOf;

    // Results at boundaries 0..known, filled in order on demand.
    private final StateVector[] stateAt;
    private final double[] propellantAt;
    private final boolean[] guaranteedTo;
    private int known;
    /** Why boundary {@code known + 1} could not be reached, once that has been tried. */
    private FlightResult.Failure blocked;

    // Made on first use, one for each interval.
    private final BurnIntegrator[] integrators;
    /** The interval's coast: from its start, or from where the tank ran dry inside its burn. */
    private final PreparedCoast[] coasts;
    /** The craft at the first microsecond at which the tank is dry inside the interval's burn. */
    private final Outcome[] whenEmpty;

    /**
     * @param mu gravitational parameter of the central body, m³/s²; 0 for no gravity
     * @param propulsion the craft's engine and dry mass
     * @param anchor the known starting state
     * @param burns the burns, in increasing time order and not overlapping; copied
     */
    public FlightPath(double mu, Propulsion propulsion, FlightState anchor, List<Burn> burns) {
        this.propulsion = Objects.requireNonNull(propulsion, "propulsion");
        this.anchor = Objects.requireNonNull(anchor, "anchor");
        List<Burn> copy = List.copyOf(burns);
        if (!(mu >= 0.0 && mu < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("mu must be finite and >= 0: " + mu);
        }
        Vector3 r = anchor.state().position();
        if (mu > 0.0 && r.x() == 0.0 && r.y() == 0.0 && r.z() == 0.0) {
            throw new IllegalArgumentException("anchor position must not be zero when mu > 0");
        }
        for (int i = 0; i < copy.size(); i++) {
            Burn burn = copy.get(i);
            if (burn.start() < anchor.time()) {
                throw new IllegalArgumentException(
                        "burn " + i + " starts before the anchor time " + anchor.time());
            }
            if (i > 0 && copy.get(i - 1).end() > burn.start()) {
                throw new IllegalArgumentException(
                        "burns " + (i - 1) + " and " + i + " are out of order or overlap");
            }
        }
        this.mu = mu;

        long[] times = new long[1 + 2 * copy.size()];
        Burn[] covering = new Burn[times.length];
        times[0] = anchor.time();
        int last = 0;
        for (Burn burn : copy) {
            if (burn.start() != times[last]) {
                times[++last] = burn.start();
            }
            covering[last] = burn;
            times[++last] = burn.end();
        }
        this.boundaries = Arrays.copyOf(times, last + 1);
        this.burnOf = Arrays.copyOf(covering, last + 1);
        this.stateAt = new StateVector[last + 1];
        this.propellantAt = new double[last + 1];
        this.guaranteedTo = new boolean[last + 1];
        this.integrators = new BurnIntegrator[last + 1];
        this.coasts = new PreparedCoast[last + 1];
        this.whenEmpty = new Outcome[last + 1];
        stateAt[0] = anchor.state();
        propellantAt[0] = anchor.propellant();
        guaranteedTo[0] = true;
    }

    /**
     * The craft at {@code time}, or the reason why no state can be given.
     *
     * @throws IllegalArgumentException if {@code time} is before the anchor's time
     */
    public synchronized FlightResult at(long time) {
        if (time < anchor.time()) {
            throw new IllegalArgumentException(
                    "time " + time + " is before the anchor time " + anchor.time());
        }
        if (time == anchor.time()) {
            return new FlightResult.Success(anchor, thrusting(0, anchor.propellant()), true);
        }
        int found = Arrays.binarySearch(boundaries, time);
        // A boundary's state belongs to the interval that ends there.
        int interval = found >= 0 ? found - 1 : -found - 2;
        while (known < interval) {
            if (blocked != null) {
                return blocked;
            }
            Outcome end = evaluate(known, boundaries[known + 1]);
            if (end.failure != null) {
                blocked = end.failure;
                return blocked;
            }
            stateAt[known + 1] = end.state;
            propellantAt[known + 1] = end.propellant;
            guaranteedTo[known + 1] = guaranteedTo[known] && end.guaranteed;
            known++;
        }
        Outcome out = evaluate(interval, time);
        if (out.failure != null) {
            return out.failure;
        }
        // Whether the engine is firing belongs to the interval that contains the time.
        int containing = found >= 0 ? found : interval;
        return new FlightResult.Success(new FlightState(time, out.state, out.propellant),
                thrusting(containing, out.propellant), guaranteedTo[interval] && out.guaranteed);
    }

    /**
     * The first universe time, in µs, at which the propellant is exactly zero, or empty if the
     * burns never use it up. Depends only on the burns and the propellant: nothing is integrated.
     */
    public OptionalLong propellantExhaustedAt() {
        double propellant = anchor.propellant();
        if (propellant == 0.0) {
            return OptionalLong.of(anchor.time());
        }
        for (int i = 0; i + 1 < boundaries.length; i++) {
            if (burnOf[i] == null) {
                continue;
            }
            MassFlow flow = new MassFlow(propulsion, burnOf[i], propellant);
            long from = boundaries[i];
            long to = boundaries[i + 1];
            double atEnd = flow.propellantAt(seconds(from, to));
            if (atEnd == 0.0) {
                return OptionalLong.of(firstEmpty(flow, from, to));
            }
            propellant = atEnd;
        }
        return OptionalLong.empty();
    }

    /** The first microsecond after {@code from} with no propellant, given that {@code to} has none. */
    private static long firstEmpty(MassFlow flow, long from, long to) {
        long withFuel = from;
        long empty = to;
        while (empty - withFuel > 1) {
            long middle = withFuel + (empty - withFuel) / 2;
            if (flow.propellantAt(seconds(from, middle)) == 0.0) {
                empty = middle;
            } else {
                withFuel = middle;
            }
        }
        return empty;
    }

    private boolean thrusting(int interval, double propellant) {
        return burnOf[interval] != null && propellant > 0.0;
    }

    /** The one double that {@link MicrosecondPropagation#remainder} completes. */
    private static double seconds(long from, long to) {
        return MicrosecondPropagation.seconds(to - from);
    }

    /** A state inside one interval, or a failure. {@code guaranteed} covers this interval only. */
    private record Outcome(StateVector state, double propellant, boolean guaranteed,
            FlightResult.Failure failure) {
        static Outcome failed(FlightFailure reason, String message) {
            return new Outcome(null, 0.0, false, new FlightResult.Failure(reason, message));
        }
    }

    /** Evaluates interval {@code i} at a time after its start and no later than its end. */
    private Outcome evaluate(int i, long time) {
        double propellant = propellantAt[i];
        Burn burn = burnOf[i];
        if (burn == null || !(propellant > 0.0)) {
            return coast(i, stateAt[i], propellant, boundaries[i], time);
        }
        MassFlow flow = new MassFlow(propulsion, burn, propellant);
        if (flow.propellantAt(seconds(boundaries[i], time)) > 0.0) {
            return powered(i, flow, time);
        }
        long dry = firstEmpty(flow, boundaries[i], time);
        if (whenEmpty[i] == null) {
            whenEmpty[i] = powered(i, flow, dry);
        }
        Outcome empty = whenEmpty[i];
        if (time == dry || empty.failure != null) {
            return empty;
        }
        // CR-1: the rest of the interval is a coast that starts from the state shown at that instant.
        Outcome end = coast(i, empty.state, empty.propellant, dry, time);
        if (end.failure != null) {
            return end;
        }
        return new Outcome(end.state, end.propellant, empty.guaranteed && end.guaranteed, null);
    }

    /** A coast from the state {@code from} at {@code start} to a later {@code time}. */
    private Outcome coast(int i, StateVector from, double propellant, long start, long time) {
        if (mu == 0.0) {
            long micros = time - start;
            return straight(from, propellant, seconds(start, time),
                    MicrosecondPropagation.remainder(micros), micros <= MAX_LINEAR_COAST_MICROS);
        }
        if (coasts[i] == null) {
            coasts[i] = new PreparedCoast(from, mu);
        }
        return coasted(coasts[i], coasts[i].at(start, time), propellant);
    }

    /**
     * The burn of interval {@code i} at a time no later than the first microsecond at which its tank
     * is dry. At that microsecond the engine has stopped at the exact instant before it, and the
     * craft has coasted for the rest, which is less than a microsecond.
     */
    private Outcome powered(int i, MassFlow flow, long time) {
        StateVector from = stateAt[i];
        double propellant = propellantAt[i];
        long micros = time - boundaries[i];
        double elapsed = seconds(boundaries[i], time);
        // What the double above leaves out of the elapsed time.
        double elapsedLow = MicrosecondPropagation.remainder(micros);
        Burn burn = burnOf[i];
        BurnIntegrator integrator = integrators[i];
        if (integrator == null) {
            integrator = new BurnIntegrator(mu, propulsion, burn, from, propellant, flow,
                    BurnIntegrator.DEFAULT_MAX_STEPS);
            integrators[i] = integrator;
        }
        double left = flow.propellantAt(elapsed);
        double powered = left > 0.0 ? elapsed : Math.min(flow.secondsToEmpty, elapsed);
        Sample sample;
        try {
            sample = integrator.at(powered, powered == elapsed ? elapsedLow : 0.0);
        } catch (Stopped stopped) {
            return Outcome.failed(stopped.reason, stopped.getMessage());
        }

        double dry = propulsion.dryMass();
        double turn = integrator.turnRate();
        double peakThrust = burn.throttle() * propulsion.maxThrust() / (dry + left);
        boolean guaranteed = (mu == 0.0 || (mu >= 1e9 && mu <= 2e20))
                && dry >= 1.0 && dry <= 1e9
                && propellant <= 1e9 && (dry + propellant) / dry <= 100.0
                && propulsion.exhaustVelocity() >= 100.0 && propulsion.exhaustVelocity() <= 1e5
                && micros <= MAX_BURN_MICROS
                && turn <= 10.0 && turn * elapsed <= 1000.0
                && peakThrust <= 200.0
                && supported(sample.minDistance(), sample.maxDistance(), sample.maxSpeed());

        double coasting = elapsed - powered;
        // Exhaustion falls between microseconds, so keep what that subtraction rounds off too.
        double back = elapsed - coasting;
        double coastingLow =
                ((elapsed - (coasting + back)) + (back - powered)) + elapsedLow;
        if (!(coasting > 0.0)) {
            return new Outcome(sample.state(), left, guaranteed, null);
        }
        // Under a microsecond: too short to leave the range that the burn has just been checked for.
        Outcome end;
        if (mu > 0.0) {
            PreparedCoast path = new PreparedCoast(sample.state(), mu);
            end = coasted(path, path.after(coasting, coastingLow), left);
        } else {
            end = straight(sample.state(), left, coasting, coastingLow, true);
        }
        if (end.failure != null) {
            return end;
        }
        return new Outcome(end.state, left, guaranteed && end.guaranteed, null);
    }

    private boolean supported(double nearest, double farthest, double fastest) {
        // sqrt(r^3 / mu) >= 100 s
        boolean timeScale = mu == 0.0 || nearest * Math.sqrt(nearest / mu) >= 100.0;
        return timeScale && farthest <= 1e12 && fastest <= 1e5;
    }

    /** A coast about the body; the guarantee is the one of the state it starts from. */
    private static Outcome coasted(PreparedCoast path, PreparedCoast.Outcome end,
            double propellant) {
        if (end.state() == null) {
            return Outcome.failed(FlightFailure.COAST_FAILED,
                    end.reason().name() + ": " + end.message());
        }
        return new Outcome(end.state(), propellant, path.supported(), null);
    }

    /** A coast of {@code elapsed + elapsedLow} seconds without gravity. */
    private static Outcome straight(StateVector from, double propellant, double elapsed,
            double elapsedLow, boolean inRange) {
        Vector3 r = from.position();
        Vector3 v = from.velocity();
        Vector3 moved = new Vector3(Math.fma(v.x(), elapsed, r.x()),
                Math.fma(v.y(), elapsed, r.y()), Math.fma(v.z(), elapsed, r.z()));
        if (elapsedLow != 0.0) {
            moved = new Vector3(Math.fma(v.x(), elapsedLow, moved.x()),
                    Math.fma(v.y(), elapsedLow, moved.y()),
                    Math.fma(v.z(), elapsedLow, moved.z()));
        }
        if (!moved.isFinite()) {
            return Outcome.failed(FlightFailure.NUMERICAL_FAILURE,
                    "position after coasting " + elapsed + " s is not representable");
        }
        return new Outcome(new StateVector(moved, v), propellant, inRange, null);
    }

    private static double norm(Vector3 v) {
        return BurnIntegrator.norm(v.x(), v.y(), v.z());
    }
}
