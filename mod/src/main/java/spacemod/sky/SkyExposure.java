package spacemod.sky;

import java.util.List;
import spacemod.sky.SkyScene.BodyView;

/** Sky-only exposure from the apparent lit area, independent of Minecraft terrain and time. */
public record SkyExposure(float exposure, float starGain) {
    /** Corner rays are unit vectors in perimeter order; the Sun's visibility excludes occultation. */
    public static SkyExposure measure(List<BodyView> views, List<SkyVector> corners, double sunVisibility) {
        SkyVector inside = corners.get(0).plus(corners.get(2));
        SkyVector[] planes = new SkyVector[4];
        for (int i = 0; i < planes.length; i++) {
            SkyVector normal = corners.get(i).cross(corners.get((i + 1) % 4)).normalized();
            planes[i] = normal.dot(inside) >= 0 ? normal : normal.times(-1);
        }
        double viewport = triangleAngle(corners.get(0), corners.get(1), corners.get(2))
                + triangleAngle(corners.get(0), corners.get(2), corners.get(3));
        double planets = 0;
        double sun = 0;
        for (BodyView view : views) {
            double area = apparentArea(view, planes, viewport);
            if (SkyScene.SUN_ID.equals(view.body().id())) {
                // A small concentrated source has more effect on visibility than the same
                // flux spread across the scene. The visible fraction is from solid occultation.
                sun = Math.sqrt(40 * area * sunVisibility);
            } else if (view.sunDirection().length() > 0) {
                double phaseAngle = Math.acos(Math.clamp(-view.direction().dot(view.sunDirection()), -1, 1));
                double phase = (Math.sin(phaseAngle) + (Math.PI - phaseAngle) * Math.cos(phaseAngle)) / Math.PI;
                double reflectance = SkyScene.EARTH_ID.equals(view.body().id()) ? 0.28 : 0.12;
                planets += area * phase * reflectance;
            }
        }
        float exposure = (float) (3.5 / (1.0 + 1.6 * planets + 1.8 * sun));
        float starGain = (float) (0.06 + 0.17 / (1.0 + 8.0 * planets + 40.0 * sun));
        return new SkyExposure(exposure, starGain);
    }

    private static double triangleAngle(SkyVector a, SkyVector b, SkyVector c) {
        return 2 * Math.atan2(Math.abs(a.dot(b.cross(c))), 1 + a.dot(b) + b.dot(c) + c.dot(a));
    }

    private static double apparentArea(BodyView view, SkyVector[] planes, double viewport) {
        double inside = 1;
        for (SkyVector plane : planes) {
            inside = Math.min(inside, plane.dot(view.direction()));
        }
        double ratio = view.ratio();
        double edge = Math.clamp(0.5 + 0.5 * inside / ratio, 0, 1);
        double coverage = edge * edge * (3 - 2 * edge);
        double solidAngle = 2 * Math.PI * ratio * ratio / (1 + Math.sqrt(1 - ratio * ratio));
        return coverage * Math.min(1, solidAngle / viewport);
    }
}
