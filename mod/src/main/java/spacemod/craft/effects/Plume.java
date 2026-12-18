package spacemod.craft.effects;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import spacemod.craft.CraftDesign;
import spacemod.craft.math.Vec;

/**
 * The shape of one glowing gas volume, as the plume shader takes it. Positions are relative to the
 * craft's centre, in craft-local axes, so the volume turns with the hull. All sizes are blocks.
 *
 * @param nozzle centre of the nozzle exit
 * @param axis unit direction the gas leaves in; along a craft axis
 * @param length where the glow has faded to nothing
 * @param exitRadius radius of the gas at the nozzle
 * @param spread growth of the radius per block travelled; vacuum plumes keep widening
 * @param intensity overall brightness, 0 to 1
 * @param main true for the engine, false for an attitude jet, which the shader colours differently
 */
public record Plume(Vec nozzle, Vec axis, double length, double exitRadius, double spread,
                    double intensity, boolean main) {
    /** The engine at a throttle from 0 to 1: longer and brighter with more of it. */
    public static Plume main(double throttle) {
        double t = Math.max(0, Math.min(1, throttle));
        return new Plume(centred(CraftEffects.MAIN_EXHAUST.origin()), CraftEffects.MAIN_EXHAUST.direction(),
                5 + 8 * t, NozzleGeometry.BELL_EXIT_RADIUS * 0.92, 0.34, 0.55 + 0.45 * t, true);
    }

    public static Plume jet(CraftEffects.EffectEmitter emitter) {
        return new Plume(centred(emitter.origin()), emitter.direction(),
                2.2, NozzleGeometry.JET_EXIT_RADIUS * 1.3, 0.30, 0.95, false);
    }

    private static Vec centred(Vec designPoint) {
        return designPoint.sub(CraftDesign.CENTRE);
    }

    /** Half-width of the box that holds the volume; the glow is negligible outside it. */
    private double reach() {
        return 1.7 * (exitRadius + spread * length);
    }

    public Vec boxMin() {
        return corner(false);
    }

    public Vec boxMax() {
        return corner(true);
    }

    /**
     * The part of the screen the box can cover, as low x, low y, high x, high y in normalized
     * device coordinates: all of it if the box reaches behind the camera, and empty (low not below
     * high) if it is wholly off screen.
     *
     * @param clipFromLocal from craft-local coordinates about the craft's centre to clip space
     */
    public float[] screenRect(Matrix4f clipFromLocal) {
        Vec low = boxMin();
        Vec high = boxMax();
        float[] rect = {1, 1, -1, -1};
        Vector4f p = new Vector4f();
        for (int i = 0; i < 8; i++) {
            clipFromLocal.transform(p.set((float) ((i & 1) == 0 ? low.x() : high.x()),
                    (float) ((i & 2) == 0 ? low.y() : high.y()),
                    (float) ((i & 4) == 0 ? low.z() : high.z()), 1));
            if (p.w < 0.1f) {
                return new float[] {-1, -1, 1, 1};
            }
            rect[0] = Math.min(rect[0], p.x / p.w);
            rect[1] = Math.min(rect[1], p.y / p.w);
            rect[2] = Math.max(rect[2], p.x / p.w);
            rect[3] = Math.max(rect[3], p.y / p.w);
        }
        rect[0] = Math.max(rect[0], -1);
        rect[1] = Math.max(rect[1], -1);
        rect[2] = Math.min(rect[2], 1);
        rect[3] = Math.min(rect[3], 1);
        return rect;
    }

    // From the nozzle exit to `length` along the axis, `reach` to each side across it.
    private Vec corner(boolean high) {
        return new Vec(
                bound(nozzle.x(), axis.x(), high),
                bound(nozzle.y(), axis.y(), high),
                bound(nozzle.z(), axis.z(), high));
    }

    private double bound(double start, double along, boolean high) {
        if (Math.abs(along) > 0.5) {
            double end = start + along * length;
            return high ? Math.max(start, end) : Math.min(start, end);
        }
        return start + (high ? reach() : -reach());
    }
}
