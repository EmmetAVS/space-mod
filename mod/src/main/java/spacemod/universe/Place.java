package spacemod.universe;

import java.util.UUID;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Where a player who is away, or a group of things left behind, is (REGION-04 R10). */
public sealed interface Place {
    /** On an orbit of its own. */
    record Coasting(CoastingOrbit orbit) implements Place {}

    /**
     * Kept in place by a craft or structure.
     *
     * @param offset from the craft's centre in its own axes, or from the structure's anchor in
     *     Minecraft's; zero for a group of things, each of which has its own
     */
    record With(UUID object, Vec offset) implements Place {}

    /** The state of a point at {@code offset}, in Minecraft's axes, from one that moves with {@code state}. */
    static AstroState beside(AstroState state, Vec offset) {
        return state == null ? null : new AstroState(state.body(), state.t(), new StateVector(
                state.state().position().plus(NativeAxes.toAstro(new Vector3(offset.x(), offset.y(), offset.z()))),
                state.state().velocity()));
    }

    /** At a Minecraft position in the space dimension: things in the parking area or a cell without a region. */
    record At(Vec position) implements Place {}
}
