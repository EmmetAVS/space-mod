package world01.math;

import spacemod.craft.math.Quat;
import spacemod.frames.AstroState;

/** One craft in space; the rotation is in the space dimension's axes. */
public record SpaceState(AstroState state, Quat rotation) {}
