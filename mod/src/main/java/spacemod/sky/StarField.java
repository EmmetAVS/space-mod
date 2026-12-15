package spacemod.sky;

import java.util.List;
import spacemod.sky.StarCatalog.Star;

/**
 * Billboard geometry for the stars: one quad of directions per star in native axes, with the
 * star's colour and brightness. The renderer sends each vertex as a direction from the viewer, so
 * stars are fixed on the sky whatever the viewer's position (R6).
 *
 * <p>Vertex layout: {@code x, y, z, u, v, r, g, b, a}; {@code u, v} run from -1 to 1 across the quad
 * and the fragment shader fades the star out towards radius 1.
 */
public final class StarField {
    public static final int FLOATS_PER_VERTEX = 9;

    /** Angular radius of a star's quad in degrees; never smaller for a brighter star. */
    public static double radiusDegrees(double magnitude) {
        double m = Math.max(-1.5, Math.min(6.5, magnitude));
        return 0.10 + 0.03 * (6.5 - m);
    }

    /** Peak alpha, 0.35 at magnitude 6.5 rising to 1 by magnitude 0.5; never lower when brighter. */
    public static double brightness(double magnitude) {
        double b = 0.35 + 0.65 * (6.5 - magnitude) / 6.0;
        return Math.max(0.35, Math.min(1.0, b));
    }

    public static float[] build(List<Star> stars) {
        float[] out = new float[stars.size() * 4 * FLOATS_PER_VERTEX];
        int n = 0;
        double[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (Star star : stars) {
            SkyVector dir = star.direction().toNative();
            SkyVector reference = Math.abs(dir.y()) < 0.9 ? new SkyVector(0, 1, 0)
                    : new SkyVector(1, 0, 0);
            SkyVector t = dir.cross(reference).normalized();
            SkyVector b = dir.cross(t);
            double size = Math.toRadians(radiusDegrees(star.magnitude()));
            double[] rgb = StarColour.rgb(star.colourIndex());
            float alpha = (float) brightness(star.magnitude());
            for (double[] c : corners) {
                SkyVector p = dir.plus(t.times(c[0] * size)).plus(b.times(c[1] * size));
                out[n++] = (float) p.x();
                out[n++] = (float) p.y();
                out[n++] = (float) p.z();
                out[n++] = (float) c[0];
                out[n++] = (float) c[1];
                out[n++] = (float) rgb[0];
                out[n++] = (float) rgb[1];
                out[n++] = (float) rgb[2];
                out[n++] = alpha;
            }
        }
        return out;
    }

    private StarField() {}
}
