package spacemod.sky;

/** A 3-vector of doubles. Minimal on purpose: CORE-03 owns general frame maths. */
public record SkyVector(double x, double y, double z) {
    public static final SkyVector ZERO = new SkyVector(0, 0, 0);

    public SkyVector plus(SkyVector o) {
        return new SkyVector(x + o.x, y + o.y, z + o.z);
    }

    public SkyVector minus(SkyVector o) {
        return new SkyVector(x - o.x, y - o.y, z - o.z);
    }

    public SkyVector times(double s) {
        return new SkyVector(x * s, y * s, z * s);
    }

    public double dot(SkyVector o) {
        return x * o.x + y * o.y + z * o.z;
    }

    public SkyVector cross(SkyVector o) {
        return new SkyVector(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
    }

    public double length() {
        return Math.sqrt(dot(this));
    }

    public SkyVector normalized() {
        return times(1.0 / length());
    }

    public boolean isFinite() {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    /**
     * The rotation M of CORE-02 section 5, from astronomical axes (+Z ecliptic north) to the space
     * dimension's native axes (+x east, +y up, +z south): {@code (X, Y, Z) -> (X, Z, -Y)}.
     */
    public SkyVector toNative() {
        return new SkyVector(x, z, -y);
    }

    /** Inverse of {@link #toNative()}. */
    public SkyVector fromNative() {
        return new SkyVector(x, -z, y);
    }
}
