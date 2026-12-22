package spacemod.trajectory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * A craft under power about one catalog body: an adapter over {@link FlightPath} (CORE-07 R3.2).
 *
 * <p>{@link #at} equals {@code FlightPath.at} with the body added. Segment boundaries are the
 * anchor and each instant at which the engine starts or stops: a burn's start (cause
 * {@code BURN_START}), its end ({@code BURN_END}) or the exhaustion of the propellant
 * ({@code PROPELLANT_EXHAUSTED}). Burns that follow one another with no gap do not start or stop
 * the engine and make no boundary. Powered segments are not warp eligible.
 *
 * <p>Thread-safe.
 */
public final class PoweredTrajectory implements Trajectory {
    public static final String MODEL = "spacemod:powered-flight";

    private final String body;
    private final double mu;
    private final Propulsion propulsion;
    private final FlightState anchor;
    private final List<Burn> burns;
    private final boolean accuracyLost;
    private final FlightPath path;

    /** Segment starts, ascending; {@code starts[0]} is the anchor's time. */
    private final long[] starts;
    private final Segment.Cause[] causes;
    /** Whether the engine fires throughout segment {@code i}. */
    private final boolean[] firing;

    /**
     * @param catalog the bodies
     * @param body the central body's id
     * @param propulsion the craft's engine and dry mass
     * @param anchor the known starting state
     * @param burns the burns, in increasing time order and not overlapping
     * @param accuracyLost whether the record says accuracy was lost before the anchor
     * @throws IllegalArgumentException if the body is unknown or {@link FlightPath} rejects the
     *     arguments
     */
    public PoweredTrajectory(BodyCatalog catalog, String body, Propulsion propulsion,
            FlightState anchor, List<Burn> burns, boolean accuracyLost) {
        Objects.requireNonNull(catalog, "catalog");
        this.body = Objects.requireNonNull(body, "body");
        this.mu = catalog.body(body).mu();
        this.propulsion = Objects.requireNonNull(propulsion, "propulsion");
        this.anchor = Objects.requireNonNull(anchor, "anchor");
        this.burns = List.copyOf(burns);
        this.accuracyLost = accuracyLost;
        this.path = new FlightPath(mu, propulsion, anchor, this.burns);

        // The engine fires on [start, min(end, exhaustion)) of each burn; adjacent intervals merge.
        OptionalLong exhausted = path.propellantExhaustedAt();
        long exhaustion = exhausted.orElse(Long.MAX_VALUE);
        List<long[]> thrust = new ArrayList<>();
        for (Burn burn : this.burns) {
            if (burn.start() >= exhaustion) {
                break;
            }
            long end = Math.min(burn.end(), exhaustion);
            if (!thrust.isEmpty() && thrust.get(thrust.size() - 1)[1] == burn.start()) {
                thrust.get(thrust.size() - 1)[1] = end;
            } else {
                thrust.add(new long[] {burn.start(), end});
            }
        }
        List<Long> startList = new ArrayList<>();
        List<Segment.Cause> causeList = new ArrayList<>();
        List<Boolean> firingList = new ArrayList<>();
        startList.add(anchor.time());
        causeList.add(Segment.Cause.ANCHOR);
        firingList.add(false);
        for (long[] interval : thrust) {
            if (interval[0] == anchor.time()) {
                firingList.set(0, true);
            } else {
                startList.add(interval[0]);
                causeList.add(Segment.Cause.BURN_START);
                firingList.add(true);
            }
            if (interval[1] != Long.MAX_VALUE) {
                startList.add(interval[1]);
                causeList.add(exhausted.isPresent() && exhaustion == interval[1]
                        ? Segment.Cause.PROPELLANT_EXHAUSTED : Segment.Cause.BURN_END);
                firingList.add(false);
            }
        }
        this.starts = startList.stream().mapToLong(Long::longValue).toArray();
        this.causes = causeList.toArray(new Segment.Cause[0]);
        this.firing = new boolean[firingList.size()];
        for (int i = 0; i < firing.length; i++) {
            firing[i] = firingList.get(i);
        }
    }

    @Override
    public long start() {
        return anchor.time();
    }

    private int index(long t) {
        if (t < anchor.time()) {
            throw new IllegalArgumentException(
                    "t = " + t + " is before the start " + anchor.time());
        }
        int found = Arrays.binarySearch(starts, t);
        return found >= 0 ? found : -found - 2;
    }

    @Override
    public Segment segment(long t) {
        int i = index(t);
        long end = i + 1 < starts.length ? starts[i + 1] : Long.MAX_VALUE;
        return new Segment(starts[i], end, body, mu, MODEL, false, causes[i]);
    }

    @Override
    public TrajectoryResult at(long t) {
        index(t);
        FlightResult result = path.at(t);
        if (result instanceof FlightResult.Failure failure) {
            return new TrajectoryResult.Failure(failure.reason() + ": " + failure.message());
        }
        FlightResult.Success ok = (FlightResult.Success) result;
        FlightState state = ok.state();
        return new TrajectoryResult.Success(new AstroState(body, t, state.state()),
                OptionalDouble.of(state.propellant()), ok.accuracyGuaranteed() && !accuracyLost);
    }

    @Override
    public Optional<Bound> bound(long from, long to) {
        int i = index(from);
        long end = i + 1 < starts.length ? starts[i + 1] : Long.MAX_VALUE;
        if (from > to || to > end) {
            throw new IllegalArgumentException(
                    "bound needs from <= to <= the end of from's segment: " + from + ", " + to);
        }
        long mid = from + ((to - from) >>> 1);
        long half = Math.max(mid - from, to - mid);
        double h = half / 1e6;
        if (!(at(mid) instanceof TrajectoryResult.Success middle)) {
            return Optional.empty();
        }
        double other = 0.0;
        if (firing[i]) {
            if (!(at(to) instanceof TrajectoryResult.Success last)) {
                return Optional.empty();
            }
            double mass = propulsion.dryMass() + last.propellant().orElse(0.0);
            for (Burn burn : burns) {
                if (burn.end() > from && burn.start() <= to) {
                    other = Math.max(other, burn.throttle() * propulsion.maxThrust() / mass);
                }
            }
        }
        StateVector s = middle.state().state();
        double r = s.position().norm();
        double speed = s.velocity().norm();
        double gravity = 0.0;
        if (mu > 0.0) {
            if (!(r > 0.0)) {
                return Optional.empty();
            }
            gravity = mu / ((r / 2) * (r / 2));
        }
        double reach = speed * h + 0.5 * (gravity + other) * h * h;
        // With gravity the path must stay at least half as far from the body as the midpoint is,
        // or the gravity bound above does not hold over the interval.
        if (mu > 0.0 && !(reach <= r / 2)) {
            return Optional.empty();
        }
        double max = (r + reach) * (1 + 1e-12);
        double min = Math.max(0.0, (r - reach) * (1 - 1e-12));
        // The integrator's jitter is not characterised, so the error is the R3.4 ceiling, of the
        // distance returned: widen by more than the error first.
        max += 2 * Jitter.ceiling(max);
        double error = Jitter.ceiling(max);
        min = Math.max(0.0, min - error);
        if (mu > 0.0 && !(min > 0.0) || !(max < Double.POSITIVE_INFINITY)) {
            return Optional.empty();
        }
        return Optional.of(new Bound(min, max, other, error));
    }
}
