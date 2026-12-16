package spacemod.coast;

import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.FailureReason;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.time.UniverseTime;

/**
 * Unpowered two-body motion about one catalog body (FLY-01 R2), held as an anchor: a state at one
 * universe time, from which the state at any other time is computed.
 *
 * <p>The anchor only ever moves by whole hops of {@link #HOP_MICROS}, so it always lies on the grid
 * {@code t0 + k * HOP_MICROS} and the state at a later time is the same, bit for bit, whenever the
 * anchor was advanced and however often it was asked for (CORE-02 section 3). Do not add another
 * way for the anchor to move. {@link #stateAt} does not move it, so asking about a future time
 * cannot change what is answered for an earlier one.
 *
 * <p>Any anchor is accepted; the limits on orbits an operator may place are in {@link Placement}.
 * Not thread-safe.
 */
public final class CoastingOrbit {
    public static final long HOP_MICROS = 30L * 86_400 * 1_000_000;

    private static final KeplerPropagator PROPAGATOR = new KeplerPropagator();

    /** The state at a time, or why there is none. */
    public sealed interface Result {}

    public record At(AstroState state) implements Result {}

    public record Failed(FailureReason reason, String message) implements Result {}

    private final double mu;
    private AstroState anchor;

    /** @throws IllegalArgumentException if the catalog has no body with the anchor's id */
    public CoastingOrbit(AstroState anchor, BodyCatalog catalog) {
        this.mu = catalog.body(anchor.body()).mu();
        this.anchor = anchor;
    }

    public AstroState anchor() {
        return anchor;
    }

    /** The state at universe time {@code t}. Changes nothing. */
    public Result stateAt(long t) {
        Result base = hopTowards(t);
        if (!(base instanceof At at) || at.state().t() == t) {
            return base;
        }
        return propagate(at.state(), t);
    }

    /**
     * Moves the anchor by as many whole hops as lie strictly before {@code now}. Call it only with
     * the clock's current value. A hop that fails leaves the anchor where it was.
     *
     * @return whether the anchor moved
     */
    public boolean advanceTo(long now) {
        if (hopTowards(now) instanceof At at && at.state().t() != anchor.t()) {
            anchor = at.state();
            return true;
        }
        return false;
    }

    private Result hopTowards(long t) {
        AstroState from = anchor;
        while (t - from.t() > HOP_MICROS) {
            Result hopped = propagate(from, from.t() + HOP_MICROS);
            if (!(hopped instanceof At at)) {
                return hopped;
            }
            from = at.state();
        }
        return new At(from);
    }

    private Result propagate(AstroState from, long to) {
        PropagationResult result = PROPAGATOR.propagate(
                from.state(), mu, UniverseTime.secondsBetween(from.t(), to));
        if (result instanceof PropagationResult.Success success) {
            StateVector state = success.state();
            return new At(new AstroState(from.body(), to, state));
        }
        PropagationResult.Failure failure = (PropagationResult.Failure) result;
        return new Failed(failure.reason(), failure.message());
    }
}
