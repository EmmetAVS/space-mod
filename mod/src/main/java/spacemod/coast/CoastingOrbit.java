package spacemod.coast;

import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.FailureReason;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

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

    /** @param accuracyGuaranteed whether every step of the coast from the anchor was guaranteed */
    public record At(AstroState state, boolean accuracyGuaranteed) implements Result {}

    public record Failed(FailureReason reason, String message) implements Result {}

    private final double mu;
    private AstroState anchor;
    private boolean accuracyLost;

    /** @throws IllegalArgumentException if the catalog has no body with the anchor's id */
    public CoastingOrbit(AstroState anchor, BodyCatalog catalog) {
        this(anchor, catalog, false);
    }

    /** @param accuracyLost whether an earlier step that moved the anchor was not guaranteed */
    public CoastingOrbit(AstroState anchor, BodyCatalog catalog, boolean accuracyLost) {
        this.mu = catalog.body(anchor.body()).mu();
        this.anchor = unsigned(anchor);
        this.accuracyLost = accuracyLost;
    }

    /** Sticks once true: CORE-04 section 3. */
    public boolean accuracyLost() {
        return accuracyLost;
    }

    public AstroState anchor() {
        return anchor;
    }

    /** The state at universe time {@code t}. Changes nothing. */
    public Result stateAt(long t) {
        try {
            return result(HopCoast.stateAt(anchor, mu, t));
        } catch (ArithmeticException tooFar) {
            // A saved anchor time may be any long.
            return new Failed(FailureReason.NUMERICAL_FAILURE, "the time is too far from the anchor's");
        }
    }

    /**
     * Moves the anchor by as many whole hops as lie strictly before {@code now}. Call it only with
     * the clock's current value, which is never negative. A hop that fails leaves the anchor at the
     * last one that succeeded.
     *
     * @return whether the anchor moved
     */
    public boolean advanceTo(long now) {
        boolean moved = false;
        while (anchor.t() < now - HOP_MICROS) {
            // One hop at a time, so that a later hop failing does not lose the earlier ones.
            if (!(HopCoast.reanchor(anchor, mu, anchor.t() + HOP_MICROS + 1) instanceof CoastResult.Success hop)
                    || hop.state().t() == anchor.t()) {
                break;
            }
            accuracyLost |= !hop.accuracyGuaranteed();
            anchor = unsigned(hop.state());
            moved = true;
        }
        return moved;
    }

    // NBT writes -0.0 as 0.0: the anchor that is saved must be the one that is used.
    private static AstroState unsigned(AstroState state) {
        Vector3 r = state.state().position();
        Vector3 v = state.state().velocity();
        return new AstroState(state.body(), state.t(), new StateVector(
                new Vector3(r.x() + 0.0, r.y() + 0.0, r.z() + 0.0),
                new Vector3(v.x() + 0.0, v.y() + 0.0, v.z() + 0.0)));
    }

    private static Result result(CoastResult coast) {
        if (coast instanceof CoastResult.Success success) {
            return new At(success.state(), success.accuracyGuaranteed());
        }
        CoastResult.Failure failure = (CoastResult.Failure) coast;
        return new Failed(failure.reason(), failure.message());
    }
}
