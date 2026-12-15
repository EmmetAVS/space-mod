package spacemod.orbit;

/**
 * An immutable three-dimensional Cartesian vector of doubles, in SI units.
 *
 * <p>{@link #cross} evaluates each component as a fused-multiply-add "difference of products"
 * (Kahan's algorithm), which stays accurate when the two products nearly cancel, for example
 * the angular momentum of a nearly radial trajectory.
 */
public record Vector3(double x, double y, double z) {

    /** The zero vector. */
    public static final Vector3 ZERO = new Vector3(0.0, 0.0, 0.0);

    public Vector3 plus(Vector3 o) {
        return new Vector3(x + o.x, y + o.y, z + o.z);
    }

    public Vector3 minus(Vector3 o) {
        return new Vector3(x - o.x, y - o.y, z - o.z);
    }

    public Vector3 scale(double s) {
        return new Vector3(s * x, s * y, s * z);
    }

    public double dot(Vector3 o) {
        return Math.fma(x, o.x, Math.fma(y, o.y, z * o.z));
    }

    public double norm() {
        return Math.sqrt(dot(this));
    }

    public Vector3 cross(Vector3 o) {
        return new Vector3(differenceOfProducts(y, o.z, z, o.y),
                differenceOfProducts(z, o.x, x, o.z),
                differenceOfProducts(x, o.y, y, o.x));
    }

    /** Returns a·b − c·d with an error of at most about 1.5 ulp (Kahan). */
    static double differenceOfProducts(double a, double b, double c, double d) {
        double w = c * d;
        double e = Math.fma(-c, d, w);
        double f = Math.fma(a, b, -w);
        return f + e;
    }

    /** True when every component is finite. */
    public boolean isFinite() {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }
}
