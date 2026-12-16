package spacemod.frames;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Conversion between body-centred inertial frames (CORE-02 §3). */
public final class BodyFrames {

    private static final int MAX_CHAIN = 64;

    private BodyFrames() {}

    /**
     * {@code state} in the frame of {@code toBody}, at the same instant, through the nearest
     * common ancestor of the two bodies.
     *
     * @throws IllegalArgumentException if the bodies have no common ancestor or a parent chain
     *     is longer than 64 bodies
     */
    public static AstroState convert(BodyTree tree, AstroState state, String toBody) {
        Objects.requireNonNull(tree, "tree");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(toBody, "toBody");
        if (toBody.equals(state.body())) {
            return state;
        }
        List<String> up = chain(tree, state.body());
        List<String> down = chain(tree, toBody);
        int upCount = 0;
        while (upCount < up.size() && !down.contains(up.get(upCount))) {
            upCount++;
        }
        if (upCount == up.size()) {
            throw new IllegalArgumentException(
                    state.body() + " and " + toBody + " have no common ancestor");
        }
        int downCount = down.indexOf(up.get(upCount));

        // Stop at the nearest common ancestor: going on to the root and back loses precision.
        long t = state.t();
        Vector3 r = state.state().position();
        Vector3 v = state.state().velocity();
        for (String body : up.subList(0, upCount)) {
            StateVector b = tree.stateInParent(body, t);
            r = r.plus(b.position());
            v = v.plus(b.velocity());
        }
        for (String body : down.subList(0, downCount)) {
            StateVector b = tree.stateInParent(body, t);
            r = r.minus(b.position());
            v = v.minus(b.velocity());
        }
        return Checks.astro(toBody, t, r, v);
    }

    /** {@code body} and its ancestors, nearest first. */
    private static List<String> chain(BodyTree tree, String body) {
        List<String> chain = new ArrayList<>();
        for (String b = body; b != null; b = tree.parentOf(b)) {
            if (chain.size() == MAX_CHAIN) {
                throw new IllegalArgumentException(
                        "parent chain of " + body + " is longer than " + MAX_CHAIN + " bodies");
            }
            chain.add(b);
        }
        return chain;
    }
}
