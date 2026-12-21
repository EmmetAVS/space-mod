package spacemod.events;

import java.util.Objects;
import spacemod.frames.AstroState;

/**
 * A subject as it was when an event happened.
 *
 * @param state an object's state about its central body; a body's centre in its parent's frame
 *     (zero in its own frame for the root)
 * @param accuracyGuaranteed whether the provider's accuracy guarantee held (always true for bodies)
 * @param revision the object's record revision (0 for bodies)
 */
public record SubjectState(AstroState state, boolean accuracyGuaranteed, long revision) {
    public SubjectState {
        Objects.requireNonNull(state, "state");
    }
}
