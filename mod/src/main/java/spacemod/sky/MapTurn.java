package spacemod.sky;

/**
 * How to turn a body's sphere mesh, which is built once with one prime meridian, so that it shows
 * the prime meridian of the scene being drawn. Both meridians are perpendicular to ecliptic north,
 * so the turn is about that axis, which is native +y.
 */
public final class MapTurn {
    /** A 3x3 rotation of native vectors, column-major. */
    public static float[] between(SkyVector baked, SkyVector wanted) {
        double angle = Math.atan2(wanted.y(), wanted.x()) - Math.atan2(baked.y(), baked.x());
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        return new float[] {cos, 0, -sin, 0, 1, 0, sin, 0, cos};
    }

    private MapTurn() {}
}
