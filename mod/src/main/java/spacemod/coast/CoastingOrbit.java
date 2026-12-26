package spacemod.coast;

import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.FailureReason;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Unpowered two-body motion about one catalog body (FLY-01 R2), held as an anchor: a state at one
 * universe time, from which {@link Coast} computes the state at any other time.
 *
 * <p>The anchor never moves as time passes (CORE-14 R4). A burn or a command that changes the orbit
 * makes a new one of these, so the state at a time does not depend on how the clock got there.
 *
 * <p>Any anchor is accepted; the limits on orbits an operator may place are in {@link Placement}.
 * Immutable.
 */
public final class CoastingOrbit {
    /** The state at a time, or why there is none. */
    public sealed interface Result {}

    /** @param accuracyGuaranteed whether the coast from the anchor is within {@code core}'s limits */
    public record At(AstroState state, boolean accuracyGuaranteed) implements Result {}

    public record Failed(FailureReason reason, String message) implements Result {}

    private final Coast coast;
    private final boolean accuracyLost;

    /** @throws IllegalArgumentException if the catalog has no body with the anchor's id */
    public CoastingOrbit(AstroState anchor, BodyCatalog catalog) {
        this(anchor, catalog, false);
    }

    /** @param accuracyLost whether the anchor itself is not guaranteed accurate */
    public CoastingOrbit(AstroState anchor, BodyCatalog catalog, boolean accuracyLost) {
        this.coast = Coast.of(unsigned(anchor), catalog.body(anchor.body()).mu());
        this.accuracyLost = accuracyLost;
    }

    /** Every orbit that a burn makes from this one inherits it: CORE-04 section 3. */
    public boolean accuracyLost() {
        return accuracyLost;
    }

    public AstroState anchor() {
        return coast.anchor();
    }

    /** The state at universe time {@code t}. */
    public Result stateAt(long t) {
        CoastResult result = coast.at(t);
        if (result instanceof CoastResult.Success success) {
            return new At(success.state(), success.accuracyGuaranteed());
        }
        CoastResult.Failure failure = (CoastResult.Failure) result;
        return new Failed(failure.reason(), failure.message());
    }

    // NBT writes -0.0 as 0.0: the anchor that is saved must be the one that is used.
    private static AstroState unsigned(AstroState state) {
        Vector3 r = state.state().position();
        Vector3 v = state.state().velocity();
        return new AstroState(state.body(), state.t(), new StateVector(
                new Vector3(r.x() + 0.0, r.y() + 0.0, r.z() + 0.0),
                new Vector3(v.x() + 0.0, v.y() + 0.0, v.z() + 0.0)));
    }
}
