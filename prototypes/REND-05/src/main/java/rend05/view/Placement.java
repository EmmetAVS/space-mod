package rend05.view;

import spacemod.bodies.BodyCatalog;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;

/** Where, how large and whether to draw a craft. */
public final class Placement {
    /** The hull's longest side, m. */
    public static final double HULL_LENGTH = 13;
    /** Below this many pixels of hull the point begins to appear, and below the second it replaces it. */
    public static final double POINT_BEGINS = 4;
    public static final double POINT_ALONE = 2;
    /** Kept between a scaled craft and the far plane. */
    private static final double FAR_MARGIN = 32;

    /** {@code M (r_craft − r_frame)} from the frame's native point; both states must be at one time. */
    public static Vec nativePosition(ViewFrame frame, AstroState craft) {
        // The astronomical positions are large and nearly equal: subtract them first, as doubles.
        Vector3 offset = NativeAxes.toNative(craft.state().position().minus(frame.state().state().position()));
        return frame.nativePoint().add(new Vec(offset.x(), offset.y(), offset.z()));
    }

    /**
     * The factor by which the camera-relative drawing of something {@code distance} away is shrunk about
     * the eye, so that it stays inside the far plane. The picture does not change, and farther things
     * stay farther than nearer ones.
     */
    public static double depthScale(double distance, double farPlane) {
        double near = farPlane / 2;
        if (distance <= near) {
            return 1;
        }
        double limit = farPlane - FAR_MARGIN;
        return (limit - (limit - near) * near / distance) / distance;
    }

    /** How long the hull is on the screen, in pixels, seen side on. */
    public static double hullPixels(double distance, double pixelsPerRadian) {
        return HULL_LENGTH * pixelsPerRadian / distance;
    }

    /** 1 is a hull alone, 0 a point alone; in between both are drawn. */
    public static double hullShare(double distance, double pixelsPerRadian) {
        double share = (hullPixels(distance, pixelsPerRadian) - POINT_ALONE) / (POINT_BEGINS - POINT_ALONE);
        return Math.clamp(share, 0, 1);
    }

    /** The point's brightness, 0 to 1: falls slowly with distance and never far. */
    public static double pointBrightness(double distance) {
        return Math.clamp(1 - 0.5 * Math.log10(Math.max(distance, 5_000) / 5_000), 0.6, 1);
    }

    /** Whether the body both are about hides {@code craft} from {@code viewer}. */
    public static boolean hidden(BodyCatalog bodies, AstroState viewer, AstroState craft) {
        if (!viewer.body().equals(craft.body())) {
            return false;
        }
        double radius = bodies.body(viewer.body()).radius();
        Vector3 from = viewer.state().position();
        Vector3 along = craft.state().position().minus(from);
        double length2 = along.dot(along);
        if (length2 == 0) {
            return false;
        }
        double nearest = -from.dot(along) / length2;
        if (nearest <= 0 || nearest >= 1) {
            return false;
        }
        // The nearest point of the line to the centre, through the cross product: no cancellation.
        return from.cross(along).norm() / Math.sqrt(length2) < radius;
    }

    private Placement() {}
}
