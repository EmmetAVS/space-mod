package spacemod.motion;

import core14.StandInMath;
import spacemod.frames.AstroState;

/**
 * CORE-14 R1 written by the verifier from the spec, to validate the suite on a tree that has no
 * {@code Coast}. Never part of an evaluation: core14.init.gradle refuses to use it if the tree has one.
 */
public final class Coast {
    private final AstroState anchor;
    private final StandInMath math;

    private Coast(AstroState anchor, double mu) {
        this.anchor = anchor;
        this.math = new StandInMath(anchor, mu);
    }

    public static Coast of(AstroState anchor, double mu) {
        java.util.Objects.requireNonNull(anchor);
        return new Coast(anchor, mu);
    }

    public AstroState anchor() {
        return anchor;
    }

    public CoastResult at(long t) {
        return math.at(t);
    }
}
