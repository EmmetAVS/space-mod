package region01.math;

import java.util.List;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The arithmetic of a region's origin (CORE-02 §6), with no Minecraft in it. */
public final class RegionMath {
    /** Within this many blocks of the anchor a drift has arrived. */
    public static final double DRIFT_ARRIVED = 4;

    /**
     * What replacing an origin does to everything in the region, in native axes: each object moves
     * by {@code shift} blocks and its velocity changes by {@code velocity} blocks per second.
     */
    public record Change(Vector3 shift, Vector3 velocity) {
        public static Change between(AstroState from, AstroState to) {
            requireSame(from, to);
            return new Change(NativeAxes.toNative(from.state().position().minus(to.state().position())),
                    NativeAxes.toNative(from.state().velocity().minus(to.state().velocity())));
        }
    }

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

    /** The origin after everything in the region moves by {@code shift} and gains {@code velocity}. */
    public static AstroState changed(AstroState origin, Vector3 shift, Vector3 velocity) {
        return new AstroState(origin.body(), origin.t(), new StateVector(
                origin.state().position().minus(NativeAxes.toAstro(shift)),
                origin.state().velocity().minus(NativeAxes.toAstro(velocity))));
    }

    /**
     * The origin that leaves every position where it is and makes the members' mean move towards the
     * anchor at {@code speed} blocks per second. {@code mean} and {@code velocity} are native.
     */
    public static AstroState driftStart(AstroState origin, Vector3 anchor, Vector3 mean, Vector3 velocity,
            double speed) {
        Vector3 back = anchor.minus(mean);
        double distance = back.norm();
        Vector3 wanted = distance > 0 ? back.scale(speed / distance) : Vector3.ZERO;
        return changed(origin, Vector3.ZERO, wanted.minus(velocity));
    }

    /** The origin that leaves every position where it is and stops the members' mean. */
    public static AstroState driftStop(AstroState origin, Vector3 velocity) {
        return changed(origin, Vector3.ZERO, velocity.scale(-1));
    }

    /** Whether a drift at {@code speed} is over: the mean has arrived, or is moving away again. */
    public static boolean driftArrived(Vector3 anchor, Vector3 mean, Vector3 velocity, double speed) {
        Vector3 out = mean.minus(anchor);
        return out.norm() <= Math.max(DRIFT_ARRIVED, speed * 0.1) || out.dot(velocity) >= 0;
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
