package spacemod.frames;

import java.util.Objects;
import spacemod.orbit.Vector3;
import spacemod.time.UniverseTime;

/**
 * A rotation as a unit quaternion, Hamilton convention (CORE-02 §7). The constructor accepts
 * components whose norm is within 1e-6 of 1 and stores them normalised. {@code q} and {@code -q}
 * are the same rotation but not {@code equals}.
 */
public record Rotation(double w, double x, double y, double z) {

    public static final Rotation IDENTITY = new Rotation(1, 0, 0, 0);

    public Rotation {
        Checks.finite(w, "w");
        Checks.finite(x, "x");
        Checks.finite(y, "y");
        Checks.finite(z, "z");
        if (!Checks.nearlyUnit(w, x, y, z)) {
            throw new IllegalArgumentException(
                    "not a unit quaternion: (" + w + ", " + x + ", " + y + ", " + z + ")");
        }
        double norm = Math.sqrt(Math.fma(w, w, Math.fma(x, x, Math.fma(y, y, z * z))));
        w /= norm;
        x /= norm;
        y /= norm;
        z /= norm;
    }

    /** {@code v} turned by this rotation: {@code q v q*}. */
    public Vector3 apply(Vector3 v) {
        Checks.finite(v, "v");
        return Checks.result(rotate(v));
    }

    /** {@link #apply} without argument or result checks, for use inside larger formulas. */
    Vector3 rotate(Vector3 v) {
        return rotate(w, new Vector3(x, y, z), v);
    }

    /** The opposite rotation applied to {@code v}, without checks. */
    Vector3 unrotate(Vector3 v) {
        return rotate(w, new Vector3(-x, -y, -z), v);
    }

    private static Vector3 rotate(double w, Vector3 u, Vector3 v) {
        Vector3 s = u.cross(v).scale(2);
        return v.plus(s.scale(w).plus(u.cross(s)));
    }

    public Rotation inverse() {
        return new Rotation(w, -x, -y, -z);
    }

    /** The rotation that applies {@code first} and then this one. */
    public Rotation after(Rotation first) {
        Objects.requireNonNull(first, "first");
        Rotation b = first;
        return new Rotation(
                w * b.w - x * b.x - y * b.y - z * b.z,
                w * b.x + x * b.w + y * b.z - z * b.y,
                w * b.y - x * b.z + y * b.w + z * b.x,
                w * b.z + x * b.y - y * b.x + z * b.w);
    }

    /**
     * This rotation after turning at the constant {@code angularVelocity} (rad/s, in the axes
     * this rotation maps into) from universe time {@code from} to {@code to}.
     */
    public Rotation advanced(Vector3 angularVelocity, long from, long to) {
        Checks.finite(angularVelocity, "angularVelocity");
        double seconds = UniverseTime.secondsBetween(from, to);
        double largest = Math.max(Math.abs(angularVelocity.x()),
                Math.max(Math.abs(angularVelocity.y()), Math.abs(angularVelocity.z())));
        if (largest == 0) {
            return this;
        }
        // Scaling by a power of two is exact and keeps the norm from overflowing or underflowing.
        int exponent = Math.getExponent(largest);
        if (exponent < Double.MIN_EXPONENT) {
            exponent = Double.MIN_EXPONENT;
        }
        Vector3 scaled = new Vector3(Math.scalb(angularVelocity.x(), -exponent),
                Math.scalb(angularVelocity.y(), -exponent),
                Math.scalb(angularVelocity.z(), -exponent));
        double scaledRate = scaled.norm();
        double angle = Math.scalb(scaledRate * seconds, exponent);
        if (!Double.isFinite(angle)) {
            throw new ArithmeticException("rotation angle is not finite");
        }
        // StrictMath, so that results are bit-identical however the JIT treats Math.sin.
        double s = StrictMath.sin(angle / 2) / scaledRate;
        Rotation d = new Rotation(StrictMath.cos(angle / 2),
                scaled.x() * s, scaled.y() * s, scaled.z() * s);
        return d.after(this);
    }
}
