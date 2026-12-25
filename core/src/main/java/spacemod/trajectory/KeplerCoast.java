package spacemod.trajectory;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.PreparedCoast;
import spacemod.orbit.StateVector;

/**
 * Unpowered two-body motion about one catalog body, from an anchor state (CORE-07 R3.1 as replaced
 * by CORE-14 R5 and R6).
 *
 * <p>The state at {@code t} is that of {@link spacemod.motion.Coast} for the anchor, bit for bit,
 * which is also what the mod's {@code CoastingOrbit} returns. There is one segment, without end:
 * nothing happens to a coast on its own. Immutable and thread-safe.
 */
public final class KeplerCoast implements Trajectory {
    /**
     * 30 days. Deprecated: coasts have had no hops since CORE-14, and nothing here uses this. It is
     * not marked with the annotation because code that must keep compiling treats warnings as
     * errors.
     */
    public static final long HOP_MICROS = 2_592_000_000_000L;
    public static final String MODEL = "spacemod:kepler-coast";

    private static final double WIDEN = 1e-9;

    private final String body;
    private final double mu;
    private final AstroState anchor;
    private final PreparedCoast path;
    private final boolean guaranteed;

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
        this.path = new PreparedCoast(anchor.state(), mu);
        this.guaranteed = path.supported() && !accuracyLost;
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
        requireStarted(t);
        return new Segment(anchor.t(), Long.MAX_VALUE, body, mu, MODEL, true,
                Segment.Cause.ANCHOR);
    }

    private void requireStarted(long t) {
        if (t < anchor.t()) {
            throw new IllegalArgumentException("t = " + t + " is before the start " + anchor.t());
        }
    }

    @Override
    public TrajectoryResult at(long t) {
        requireStarted(t);
        PreparedCoast.Outcome outcome = path.at(anchor.t(), t);
        if (outcome.state() == null) {
            return new TrajectoryResult.Failure(
                    "propagation failed: " + outcome.reason() + ", " + outcome.message());
        }
        return new TrajectoryResult.Success(new AstroState(body, t, outcome.state()),
                OptionalDouble.empty(), guaranteed);
    }

    @Override
    public Optional<Bound> bound(long from, long to) {
        requireStarted(from);
        if (from > to) {
            throw new IllegalArgumentException("from " + from + " is after to " + to);
        }
        StateVector a = path.at(anchor.t(), from).state();
        StateVector b = path.at(anchor.t(), to).state();
        if (a == null || b == null) {
            return Optional.empty();
        }
        double ra = a.position().norm();
        double rb = b.position().norm();
        double min = Math.min(ra, rb);
        if (path.passesPeriapsis(anchor.t(), from, to)) {
            min = Math.min(min, path.periapsis());
        }
        // An open path is farthest at one of the ends. A closed one may be anywhere up to apoapsis.
        double max = Math.max(ra, rb);
        if (path.elliptic()) {
            max = Math.max(max, path.apoapsis());
        }
        min *= 1 - WIDEN;
        max *= 1 + WIDEN;
        if (!(min > 0.0 && max < Double.POSITIVE_INFINITY)) {
            return Optional.empty();
        }
        return Optional.of(new Bound(min, max, 0.0, Jitter.error(max)));
    }
}
