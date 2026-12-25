package spacemod.motion;

import java.util.Objects;
import spacemod.frames.AstroState;
import spacemod.orbit.PreparedCoast;
import spacemod.orbit.StateVector;

/**
 * Unpowered two-body motion from one saved state, at any universe time (CORE-14 R1 to R3).
 *
 * <p>The state at an instant is always computed from the anchor, so its error does not grow with
 * the elapsed time or the number of revolutions, and nothing ever has to move the anchor: only a
 * change of the orbit replaces it. The limits, and the supported range in which
 * {@code accuracyGuaranteed} is true, are in {@code docs/orbit-engine.md}.
 *
 * <p>Immutable and thread-safe. Making one costs a few queries, so keep it while the anchor stays.
 */
public final class Coast {
    private final AstroState anchor;
    private final PreparedCoast path;

    private Coast(AstroState anchor, double mu) {
        this.anchor = anchor;
        this.path = new PreparedCoast(anchor.state(), mu);
    }

    /**
     * The coast through {@code anchor} about a body of gravitational parameter {@code mu}, m³/s².
     * Every {@code mu} and every anchor is accepted; {@link #at} says what is wrong with them.
     */
    public static Coast of(AstroState anchor, double mu) {
        return new Coast(Objects.requireNonNull(anchor, "anchor"), mu);
    }

    public AstroState anchor() {
        return anchor;
    }

    /**
     * The state at universe time {@code t}, before or after the anchor's. At the anchor's own
     * instant it is the anchor, bit for bit, whatever the anchor. Never throws.
     */
    public CoastResult at(long t) {
        PreparedCoast.Outcome outcome = path.at(anchor.t(), t);
        StateVector state = outcome.state();
        return state == null ? new CoastResult.Failure(outcome.reason(), outcome.message())
                : new CoastResult.Success(new AstroState(anchor.body(), t, state),
                        path.supported());
    }
}
