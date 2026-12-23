package spacemod.coast;

import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.FailureReason;

/**
 * Unpowered two-body motion about one catalog body (FLY-01 R2), held as an anchor: a state at one
 * universe time, from which the state at any other time is computed.
 *
 * <p>The motion and the rule for moving the anchor are {@link HopCoast}'s: the state at a later
 * time is the same, bit for bit, whenever the anchor was advanced and however often it was asked
 * for (CORE-02 section 3). Do not add another way for the anchor to move. {@link #stateAt} does
 * not move it, so asking about a future time cannot change what is answered for an earlier one.
 *
 * <p>Any anchor is accepted; the limits on orbits an operator may place are in {@link Placement}.
 * Not thread-safe.
 */
public final class CoastingOrbit {
    public static final long HOP_MICROS = HopCoast.HOP_MICROS;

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
        return result(HopCoast.stateAt(anchor, mu, t));
    }

    /**
     * Moves the anchor by as many whole hops as lie strictly before {@code now}. Call it only with
     * the clock's current value. A hop that fails leaves the anchor where it was.
     *
     * @return whether the anchor moved
     */
    public boolean advanceTo(long now) {
        if (HopCoast.reanchor(anchor, mu, now) instanceof CoastResult.Success success
                && success.state().t() != anchor.t()) {
            anchor = success.state();
            return true;
        }
        return false;
    }

    private static Result result(CoastResult coast) {
        if (coast instanceof CoastResult.Success success) {
            return new At(success.state());
        }
        CoastResult.Failure failure = (CoastResult.Failure) coast;
        return new Failed(failure.reason(), failure.message());
    }
}
