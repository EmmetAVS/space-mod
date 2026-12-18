package region01.math;

import java.util.Optional;
import java.util.function.Function;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;

/** A region's origin rule (spec R2): a coasting reference, or one member's own state. */
public final class Origin {
    private CoastingOrbit reference;
    private String followed;

    private Origin() {}

    public static Origin coasting(AstroState state) {
        Origin origin = new Origin();
        origin.replace(state);
        return origin;
    }

    public static Origin follow(String member) {
        Origin origin = new Origin();
        origin.followed = member;
        return origin;
    }

    /** The followed member, or null for a coasting reference. */
    public String followed() {
        return followed;
    }

    public String rule() {
        return followed == null ? "coasting" : "follow " + followed;
    }

    /** Makes this a coasting reference through {@code state}. */
    public void replace(AstroState state) {
        reference = new CoastingOrbit(state, Bodies.CATALOG);
        followed = null;
    }

    /** O(t). {@code members} gives a member's astronomical state at {@code t}. */
    public Optional<AstroState> at(long t, Function<String, Optional<AstroState>> members) {
        if (followed != null) {
            return members.apply(followed);
        }
        return reference.stateAt(t) instanceof CoastingOrbit.At at ? Optional.of(at.state()) : Optional.empty();
    }

    /** Keeps a long-lived reference cheap to evaluate, as the product does for craft. */
    public void advanceTo(long now) {
        if (reference != null) {
            reference.advanceTo(now);
        }
    }
}
