package spacemod.craft.math;

/** A rotation as a unit quaternion. {@code a.mul(b)} applies {@code b} first, then {@code a}. */
public record Quat(double x, double y, double z, double w) {
    public static final Quat IDENTITY = new Quat(0, 0, 0, 1);

    /** A right-handed turn of {@code radians} about the unit axis {@code axis}. */
    public static Quat about(Vec axis, double radians) {
        double s = Math.sin(radians / 2);
        return new Quat(axis.x() * s, axis.y() * s, axis.z() * s, Math.cos(radians / 2));
    }

    /** The rotation of a level craft whose nose points along a Minecraft yaw. */
    public static Quat ofYaw(double degrees) {
        return about(new Vec(0, 1, 0), -Math.toRadians(degrees));
    }

    public Quat mul(Quat o) {
        return new Quat(
                w * o.x + x * o.w + y * o.z - z * o.y,
                w * o.y - x * o.z + y * o.w + z * o.x,
                w * o.z + x * o.y - y * o.x + z * o.w,
                w * o.w - x * o.x - y * o.y - z * o.z);
    }

    public Quat conjugate() {
        return new Quat(-x, -y, -z, w);
    }

    public Quat normalized() {
        double n = Math.sqrt(x * x + y * y + z * z + w * w);
        return n == 0 || !Double.isFinite(n) ? IDENTITY : new Quat(x / n, y / n, z / n, w / n);
    }

    public Vec apply(Vec v) {
        Quat r = mul(new Quat(v.x(), v.y(), v.z(), 0)).mul(conjugate());
        return new Vec(r.x, r.y, r.z);
    }

    /** Spherical interpolation along the shorter arc; {@code t} from 0 (this) to 1 ({@code to}). */
    public Quat slerp(Quat to, double t) {
        double dot = x * to.x + y * to.y + z * to.z + w * to.w;
        double sign = dot < 0 ? -1 : 1;
        dot = Math.min(1, Math.abs(dot));
        double a = 1 - t;
        double b = t;
        if (dot < 1 - 1e-10) {
            double angle = Math.acos(dot);
            double s = Math.sin(angle);
            a = Math.sin((1 - t) * angle) / s;
            b = Math.sin(t * angle) / s;
        }
        b *= sign;
        return new Quat(a * x + b * to.x, a * y + b * to.y, a * z + b * to.z, a * w + b * to.w).normalized();
    }

    /** The angle in radians of the rotation that takes this rotation to {@code o}. */
    public double angleTo(Quat o) {
        Quat d = conjugate().mul(o);
        return 2 * Math.atan2(Math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z), Math.abs(d.w));
    }
}
