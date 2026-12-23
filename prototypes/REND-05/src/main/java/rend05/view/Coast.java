package rend05.view;

import java.util.Optional;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;

/** Unpowered motion by the product's own rule, from any anchor to any time. */
public final class Coast {
    public static Optional<AstroState> at(AstroState anchor, long t) {
        if (anchor.t() == t) {
            return Optional.of(anchor);
        }
        return new CoastingOrbit(anchor, Bodies.CATALOG).stateAt(t) instanceof CoastingOrbit.At at
                ? Optional.of(at.state()) : Optional.empty();
    }

    private Coast() {}
}
