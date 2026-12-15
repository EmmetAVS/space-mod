package spacemod.frames;

import java.util.Objects;
import spacemod.orbit.Vector3;

/** The fixed rotation {@code M} from astronomical axes to Minecraft's axes (CORE-02 §5). */
public final class NativeAxes {

    private static final double HALF = Math.sqrt(0.5);
    private static final Rotation M = new Rotation(HALF, -HALF, 0, 0);
    private static final Rotation M_INVERSE = new Rotation(HALF, HALF, 0, 0);

    private NativeAxes() {}

    /** {@code M (X, Y, Z) = (X, Z, -Y)}, exactly. */
    public static Vector3 toNative(Vector3 astro) {
        Checks.finite(astro, "astro");
        return m(astro);
    }

    /** {@code Mᵀ (x, y, z) = (x, -z, y)}, exactly. */
    public static Vector3 toAstro(Vector3 nativeVector) {
        Checks.finite(nativeVector, "nativeVector");
        return mt(nativeVector);
    }

    /** The native orientation of a craft with the given attitude: {@code M} after it. */
    public static Rotation toNative(Rotation attitude) {
        return M.after(Objects.requireNonNull(attitude, "attitude"));
    }

    /** The attitude of a craft with the given native orientation: {@code Mᵀ} after it. */
    public static Rotation toAstro(Rotation orientation) {
        return M_INVERSE.after(Objects.requireNonNull(orientation, "orientation"));
    }

    static Vector3 m(Vector3 v) {
        return new Vector3(v.x(), v.z(), -v.y());
    }

    static Vector3 mt(Vector3 v) {
        return new Vector3(v.x(), -v.z(), v.y());
    }
}
