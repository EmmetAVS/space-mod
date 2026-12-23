package spacemod.trajectory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Unpowered two-body motion about one catalog body, from an anchor state (CORE-07 R3.1).
 *
 * <p>The state at {@code t} is that of {@link HopCoast#stateAt} for the anchor, bit for bit, which
 * is also what the mod's {@code CoastingOrbit} returns. The states at the start of each hop are
 * kept in a growing list, so that a query far ahead does not redo every hop; {@code HopCoast}
 * gives the same bits from any of them as from the anchor.
 *
 * <p>Segments are the hops. Thread-safe.
 */
public final class KeplerCoast implements Trajectory {
    /** 30 days, the length of a hop and of one propagation inside CORE-01's guaranteed range. */
    public static final long HOP_MICROS = HopCoast.HOP_MICROS;
    public static final String MODEL = "spacemod:kepler-coast";

    /**
     * A query farther than this many hops (about 86,000 years) from the anchor fails instead of
     * growing the hop list without bound. Far outside any supported range; permanent, so P4 holds.
     */
    private static final long MAX_HOPS = 1L << 20;

    private static final double WIDEN = 1e-9;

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
        PropagationResult zero = ExactPropagation.propagate(anchor.state(), mu, 0);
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
        // At most one hop past the base, so this is a single propagation from it, or none.
        CoastResult result = HopCoast.stateAt(base.state, mu, t);
        if (result instanceof CoastResult.Failure failure) {
            return new TrajectoryResult.Failure(
                    "propagation failed: " + failure.reason() + ", " + failure.message());
        }
        CoastResult.Success ok = (CoastResult.Success) result;
        // HopCoast propagates nothing at the anchor itself, so it cannot tell whether the anchor
        // is inside the supported range.
        boolean guaranteed = base.guaranteed && ok.accuracyGuaranteed()
                && (t != anchor.t() || anchorGuaranteed);
        return success(ok.state(), guaranteed);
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
            PropagationResult result =
                    ExactPropagation.propagate(last.state.state(), mu, HOP_MICROS);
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
        PropagationResult result = ExactPropagation.propagate(s, mu, to - from);
        if (!(result instanceof PropagationResult.Success ok)) {
            return Optional.empty();
        }
        Diagnostics d = ok.diagnostics();
        Vector3 r0 = s.position();
        double ra = r0.norm();
        double rb = ok.state().position().norm();
        double min = d.minimumDistanceInSpan();
        double max = Math.max(ra, rb);
        double energy = s.velocity().dot(s.velocity()) / 2 - mu / ra;
        if (energy < 0.0) {
            double a = -mu / (2 * energy);
            max = Math.max(max, a * (1 + eccentricity(s, mu)));
        }
        min *= 1 - WIDEN;
        max *= 1 + WIDEN;
        if (!(min > 0.0 && max < Double.POSITIVE_INFINITY)) {
            return Optional.empty();
        }
        return Optional.of(new Bound(min, max, 0.0, Jitter.error(max)));
    }

    /**
     * The eccentricity as the length of the eccentricity vector. {@code sqrt(1 - h²/(μa))} is
     * rounding noise near a circle, and can put the apoapsis below where the object goes.
     */
    private static double eccentricity(StateVector s, double mu) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        return v.cross(r.cross(v)).scale(1 / mu).minus(r.scale(1 / r.norm())).norm();
    }
}
