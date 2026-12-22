package spacemod.trajectory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseTime;

/**
 * Unpowered two-body motion about one catalog body, from an anchor state (CORE-07 R3.1).
 *
 * <p>The state at {@code t} is computed on the hop grid of the mod's {@code CoastingOrbit}: let
 * {@code a} be the anchor; while {@code t - a.t > HOP_MICROS}, replace {@code a} by the state
 * {@link KeplerPropagator} gives after {@code HOP_MICROS}; then, if {@code t != a.t}, propagate
 * once from {@code a}. The result is bit for bit what {@code CoastingOrbit.stateAt} returns for the
 * same anchor, however the hop states were reached and in whatever order instants are asked for.
 * Hop states are kept in a growing list so that a query far ahead does not redo every hop.
 *
 * <p>Segments are the hops. Thread-safe.
 */
public final class KeplerCoast implements Trajectory {
    /** 30 days, the length of a hop and of one propagation inside CORE-01's guaranteed range. */
    public static final long HOP_MICROS = 2_592_000_000_000L;
    public static final String MODEL = "spacemod:kepler-coast";

    /**
     * A query farther than this many hops (about 86,000 years) from the anchor fails instead of
     * growing the hop list without bound. Far outside any supported range; permanent, so P4 holds.
     */
    private static final long MAX_HOPS = 1L << 20;

    private static final double WIDEN = 1e-9;

    private static final KeplerPropagator PROPAGATOR = new KeplerPropagator();

    private final String body;
    private final double mu;
    private final AstroState anchor;
    private final boolean accuracyLost;

    /** The anchor of hop k is {@code hops.get(k)}; guarded by {@code this}. */
    private final List<Hop> hops = new ArrayList<>();
    /** Why the hop chain cannot be extended, or null; guarded by {@code this}. */
    private String chainFailure;
    /** Whether the anchor propagated by zero seconds is inside the supported range. */
    private final boolean anchorGuaranteed;

    private record Hop(AstroState state, boolean guaranteed) {}

    /**
     * @param catalog the bodies; the central body is {@code anchor.body()}
     * @param anchor the state at {@code start()}
     * @param accuracyLost whether the record says accuracy was lost before the anchor; every state
     *     then reports {@code accuracyGuaranteed} false
     * @throws IllegalArgumentException if the anchor's body is not in the catalog
     */
    public KeplerCoast(BodyCatalog catalog, AstroState anchor, boolean accuracyLost) {
        Objects.requireNonNull(catalog, "catalog");
        this.anchor = Objects.requireNonNull(anchor, "anchor");
        this.body = anchor.body();
        this.mu = catalog.body(body).mu();
        this.accuracyLost = accuracyLost;
        PropagationResult zero = PROPAGATOR.propagate(anchor.state(), mu, 0.0);
        this.anchorGuaranteed = zero instanceof PropagationResult.Success s
                && s.diagnostics().accuracyGuaranteed();
        hops.add(new Hop(anchor, !accuracyLost));
    }

    /** The anchor given at construction. */
    public AstroState anchor() {
        return anchor;
    }

    @Override
    public long start() {
        return anchor.t();
    }

    @Override
    public Segment segment(long t) {
        long hop = hopIndex(t);
        long start = anchor.t() + hop * HOP_MICROS;
        long end;
        try {
            end = Math.addExact(start, HOP_MICROS);
        } catch (ArithmeticException overflow) {
            end = Long.MAX_VALUE;
        }
        return new Segment(start, end, body, mu, MODEL, true,
                hop == 0 ? Segment.Cause.ANCHOR : Segment.Cause.REANCHOR);
    }

    /** The index k with {@code anchor.t + k HOP <= t < anchor.t + (k+1) HOP}. */
    private long hopIndex(long t) {
        requireStarted(t);
        return Long.divideUnsigned(t - anchor.t(), HOP_MICROS);
    }

    private void requireStarted(long t) {
        if (t < anchor.t()) {
            throw new IllegalArgumentException("t = " + t + " is before the start " + anchor.t());
        }
    }

    @Override
    public TrajectoryResult at(long t) {
        requireStarted(t);
        long delta = t - anchor.t();
        // The anchor the rule ends up with: while t - a.t > HOP, hop. delta = 0 needs no hop.
        long hopsNeeded = delta == 0 ? 0 : Long.divideUnsigned(delta - 1, HOP_MICROS);
        if (hopsNeeded > MAX_HOPS) {
            return new TrajectoryResult.Failure(
                    "more than " + MAX_HOPS + " hops from the anchor");
        }
        Hop base;
        String why;
        synchronized (this) {
            base = hopAt(hopsNeeded);
            why = chainFailure;
        }
        if (base == null) {
            return new TrajectoryResult.Failure(why);
        }
        if (t == base.state.t()) {
            boolean guaranteed = base.guaranteed && (hopsNeeded != 0 || anchorGuaranteed);
            return success(base.state, guaranteed);
        }
        PropagationResult result = PROPAGATOR.propagate(base.state.state(), mu,
                UniverseTime.secondsBetween(base.state.t(), t));
        if (result instanceof PropagationResult.Failure failure) {
            return new TrajectoryResult.Failure(
                    "propagation failed: " + failure.reason() + ", " + failure.message());
        }
        PropagationResult.Success ok = (PropagationResult.Success) result;
        return success(new AstroState(body, t, ok.state()),
                base.guaranteed && ok.diagnostics().accuracyGuaranteed());
    }

    private TrajectoryResult success(AstroState state, boolean guaranteed) {
        return new TrajectoryResult.Success(state, OptionalDouble.empty(),
                guaranteed && !accuracyLost);
    }

    /** The anchor of hop {@code k}, or null if the chain stops before it. Needs the lock. */
    private Hop hopAt(long k) {
        while (hops.size() <= k) {
            if (chainFailure != null) {
                return null;
            }
            Hop last = hops.get(hops.size() - 1);
            PropagationResult result = PROPAGATOR.propagate(last.state.state(), mu,
                    UniverseTime.secondsBetween(0, HOP_MICROS));
            if (result instanceof PropagationResult.Failure failure) {
                chainFailure = "hop propagation failed: " + failure.reason() + ", "
                        + failure.message();
                return null;
            }
            PropagationResult.Success ok = (PropagationResult.Success) result;
            hops.add(new Hop(new AstroState(body, last.state.t() + HOP_MICROS, ok.state()),
                    last.guaranteed && ok.diagnostics().accuracyGuaranteed()));
        }
        return hops.get((int) k);
    }

    /** Seconds from the hop anchor that {@link #at} propagates from, to {@code t}. */
    private double elapsedSinceHop(long t) {
        long delta = t - anchor.t();
        long hopsNeeded = delta == 0 ? 0 : Long.divideUnsigned(delta - 1, HOP_MICROS);
        return (delta - hopsNeeded * HOP_MICROS) / 1e6;
    }

    @Override
    public Optional<Bound> bound(long from, long to) {
        requireStarted(from);
        if (from > to || to > segment(from).end()) {
            throw new IllegalArgumentException(
                    "bound needs from <= to <= the end of from's segment: " + from + ", " + to);
        }
        if (!(at(from) instanceof TrajectoryResult.Success start)) {
            return Optional.empty();
        }
        StateVector s = start.state().state();
        PropagationResult result =
                PROPAGATOR.propagate(s, mu, UniverseTime.secondsBetween(from, to));
        if (!(result instanceof PropagationResult.Success ok)) {
            return Optional.empty();
        }
        Diagnostics d = ok.diagnostics();
        Vector3 r0 = s.position();
        double ra = r0.norm();
        double rb = ok.state().position().norm();
        double min = d.minimumDistanceInSpan();
        double max = Math.max(ra, rb);
        double v2 = s.velocity().dot(s.velocity());
        double energy = v2 / 2 - mu / ra;
        double eccentricity = Double.POSITIVE_INFINITY;
        if (energy < 0.0) {
            double h = r0.cross(s.velocity()).norm();
            double a = -mu / (2 * energy);
            eccentricity = Math.sqrt(Math.max(0.0, 1 - h * h / (mu * a)));
            max = Math.max(max, a * (1 + eccentricity));
        }
        min *= 1 - WIDEN;
        max *= 1 + WIDEN;
        if (!(min > 0.0 && max < Double.POSITIVE_INFINITY)) {
            return Optional.empty();
        }
        // Fastest where closest: vis-viva at the (widened) least distance.
        double fastest = Math.sqrt(Math.max(0.0, v2 + 2 * mu * (1 / min - 1 / ra)));
        double elapsed = elapsedSinceHop(to);
        double error = Jitter.error(eccentricity, fastest, elapsed, mu / (min * min), max);
        return Optional.of(new Bound(min, max, 0.0, error));
    }
}
