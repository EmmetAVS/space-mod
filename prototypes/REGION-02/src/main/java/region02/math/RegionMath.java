package region02.math;

import java.util.List;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The arithmetic of regions (CORE-02 §6), with no Minecraft in it. Adapted from REGION-01. */
public final class RegionMath {
    /** The largest coordinated jump REGION-01 never saw, blocks. */
    public static final double INVISIBLE_JUMP = 128;

    public static Vector3 nativePosition(Vector3 anchor, AstroState origin, AstroState object) {
        return new RegionFrame(anchor, origin).toNative(object).position();
    }

    public static Vector3 nativeVelocity(Vector3 anchor, AstroState origin, AstroState object) {
        return new RegionFrame(anchor, origin).toNative(object).velocity();
    }

    /** The mean position and velocity of states about one body at one time. */
    public static AstroState mean(List<AstroState> states) {
        AstroState first = states.get(0);
        // Offsets from the first state are small, so averaging them keeps the block-scale detail.
        Vector3 r = Vector3.ZERO;
        Vector3 v = Vector3.ZERO;
        for (AstroState state : states) {
            requireSame(first, state);
            r = r.plus(state.state().position().minus(first.state().position()));
            v = v.plus(state.state().velocity().minus(first.state().velocity()));
        }
        double share = 1.0 / states.size();
        return new AstroState(first.body(), first.t(), new StateVector(
                first.state().position().plus(r.scale(share)), first.state().velocity().plus(v.scale(share))));
    }

    /**
     * What has to be added to a native position in region P (anchor, origin) to get the same object's
     * native position in region Q: {@code (A_Q − A_P) − M (r_O,Q − r_O,P)}. The same for every object.
     */
    public static Vector3 mismatch(Vector3 anchorP, AstroState originP, Vector3 anchorQ, AstroState originQ) {
        requireSame(originP, originQ);
        return anchorQ.minus(anchorP).minus(
                NativeAxes.toNative(originQ.state().position().minus(originP.state().position())));
    }

    /** What a floating object's native velocity gains on going from origin {@code from} to {@code to}, m/s. */
    public static Vector3 velocityChange(AstroState from, AstroState to) {
        requireSame(from, to);
        return NativeAxes.toNative(from.state().velocity().minus(to.state().velocity()));
    }

    /** The origin after everything in the region moves by {@code shift} blocks, velocities unchanged. */
    public static AstroState shifted(AstroState origin, Vector3 shift) {
        return new AstroState(origin.body(), origin.t(), new StateVector(
                origin.state().position().minus(NativeAxes.toAstro(shift)), origin.state().velocity()));
    }

    /**
     * The origin of a region split off in place: every object keeps its native position when the
     * anchor goes from {@code oldAnchor} to {@code newAnchor}, and the origin moves at {@code velocity}.
     */
    public static AstroState inPlace(AstroState oldOrigin, Vector3 oldAnchor, Vector3 newAnchor, AstroState velocity) {
        requireSame(oldOrigin, velocity);
        return new AstroState(oldOrigin.body(), oldOrigin.t(), new StateVector(
                oldOrigin.state().position().plus(NativeAxes.toAstro(newAnchor.minus(oldAnchor))),
                velocity.state().velocity()));
    }

    /** Whether the mean is further from the anchor than automatic recentring allows. */
    public static boolean tooFar(Vector3 anchor, Vector3 mean, double horizontal, double vertical) {
        Vector3 out = mean.minus(anchor);
        return Math.hypot(out.x(), out.z()) > horizontal || Math.abs(out.y()) > vertical;
    }

    private static void requireSame(AstroState a, AstroState b) {
        if (!a.body().equals(b.body()) || a.t() != b.t()) {
            throw new IllegalArgumentException("states about different bodies or times: " + a + ", " + b);
        }
    }

    private RegionMath() {}
}
