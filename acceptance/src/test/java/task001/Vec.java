package task001;

import spacemod.orbit.Vector3;

/**
 * Vector arithmetic for the tests. The contract defines Vector3 only as a record of x, y and
 * z, so the suite does not rely on any other Vector3 method.
 */
public final class Vec {
    private Vec() {}

    public static Vector3 scale(Vector3 a, double k) {
        return new Vector3(a.x() * k, a.y() * k, a.z() * k);
    }

    public static Vector3 plus(Vector3 a, Vector3 b) {
        return new Vector3(a.x() + b.x(), a.y() + b.y(), a.z() + b.z());
    }

    public static Vector3 minus(Vector3 a, Vector3 b) {
        return new Vector3(a.x() - b.x(), a.y() - b.y(), a.z() - b.z());
    }

    public static double dot(Vector3 a, Vector3 b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    public static Vector3 cross(Vector3 a, Vector3 b) {
        return new Vector3(a.y() * b.z() - a.z() * b.y(), a.z() * b.x() - a.x() * b.z(), a.x() * b.y() - a.y() * b.x());
    }

    public static double norm(Vector3 a) {
        return Math.sqrt(dot(a, a));
    }

    public static boolean isFinite(Vector3 a) {
        return Double.isFinite(a.x()) && Double.isFinite(a.y()) && Double.isFinite(a.z());
    }
}
