package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.frames.BodyAxes;
import spacemod.orbit.Vector3;
import spacemod.sky.SkyScene.BodyView;

class CelestialLightingTest {
    private static final SkyVector X = new SkyVector(1, 0, 0);
    private static final SkyVector Y = new SkyVector(0, 1, 0);
    private static final SkyVector Z = new SkyVector(0, 0, 1);
    private static final double RADIUS = SkyScene.EARTH.radius();

    @Test
    void changesLightAxisAndPhaseWithoutTyingLightToTheViewer() {
        SkyScene day = new SkyScene(List.of(SkyScene.EARTH), X.times(RADIUS + 400_000), X.times(1e11));
        assertEquals(0, X.minus(earth(day).sunDirection()).length(), 1e-12);
        assertEquals(1, diffuse(earth(day), X), 1e-12);
        assertEquals(0, diffuse(earth(day), Y));
        assertEquals(0, diffuse(earth(day), X.times(-1)));
        SkyScene night = day.withViewer(X.times(-RADIUS - 400_000));
        assertEquals(0, X.minus(earth(night).sunDirection()).length(), 1e-12);
        assertEquals(1, diffuse(earth(day), earth(day).direction().times(-1)), 1e-12);
        assertEquals(0, diffuse(earth(night), earth(night).direction().times(-1)));

        SkyScene overhead = new SkyScene(day.bodies(), day.viewer(), Z.times(1e11));
        assertEquals(0, Y.minus(earth(overhead).sunDirection()).length(), 1e-12);
        assertEquals(1, diffuse(earth(overhead), Y), 1e-12);
        assertEquals(0, diffuse(earth(overhead), X));
    }

    @Test
    void reflectionReferenceNeedsWaterAndDirectSunlight() {
        SkyVector normal = X;
        SkyScene scene = new SkyScene(List.of(SkyScene.EARTH), X.times(RADIUS + 400_000), X.times(1e11));
        BodyView day = earth(scene);
        assertEquals(0.037, glint(day, normal, X, 1), 0.001);
        assertTrue(glint(day, normal, new SkyVector(0.6, 0.8, 0), 1) < 0.01);
        assertEquals(0, glint(day, normal, X, 0));
        assertEquals(0, glint(day, normal.times(-1), X.times(-1), 1));
        assertEquals(0, glint(earth(new SkyScene(scene.bodies(), scene.viewer(), null)), normal, X, 1));
        assertEquals(SkyVector.ZERO, earth(new SkyScene(scene.bodies(), scene.viewer(), null)).sunDirection());
    }

    @Test
    void bothShellsRecoverTheSuppliedMapAxes() {
        double k = Math.sqrt(0.5);
        BodyAxes orientation = new BodyAxes(new Vector3(k, k, 0), new Vector3(0, 0, 1), new Vector3(k, -k, 0));
        SkyBody body = new SkyBody(SkyScene.EARTH_ID, SkyVector.ZERO, RADIUS, orientation);
        SkyVector[] normals = {new SkyVector(k, 0, -k), Y, new SkyVector(k, 0, k)};
        for (int axis = 0; axis < normals.length; axis++) {
            SkyVector n = normals[axis];
            SkyScene scene = new SkyScene(List.of(body), n.fromNative().times(RADIUS + 400_000));
            BodyView view = earth(scene);
            float[] basis = SkyOrientation.shaderMatrix(view.body().orientation());
            for (double radius : new double[] {1, 1 + 8000 / RADIUS}) {
                double t = crossing(view, view.direction(), radius);
                SkyVector hit = view.direction().times(t).minus(view.direction().times(1 / view.ratio()));
                for (int col = 0; col < 3; col++) {
                    SkyVector basisColumn = new SkyVector(basis[3 * col], basis[3 * col + 1], basis[3 * col + 2]);
                    assertEquals(col == axis ? 1 : 0, hit.dot(basisColumn) / radius, 1e-7);
                }
            }
        }
    }

    @Test
    void shellCrossingsWorkFromInsideCloudAndAir() {
        BodyView view = earth(SkyScene.defaultScene().withViewer(X.times(RADIUS + 1000)));
        double air = 1 + 100_000 / RADIUS;
        double cloud = 1 + 8000 / RADIUS;
        assertEquals(1000 / RADIUS, crossing(view, X.times(-1), 1), 1e-12);
        assertEquals(7000 / RADIUS, crossing(view, X, cloud), 1e-12);
        assertEquals(99_000 / RADIUS, crossing(view, X, air), 1e-12);
        assertFalse(Double.isFinite(crossing(view, Y, 1)));
        assertTrue(crossing(view, Y, cloud) > 0);
        assertTrue(crossing(view, Y, air) > crossing(view, Y, cloud));
    }

    @Test
    void solidSilhouetteUsesTheGroundRadiusAtEveryDistance() {
        for (double distance : new double[] {RADIUS + 1000, RADIUS + 400_000, 2 * RADIUS, 384_400_000, 1e13}) {
            BodyView view = earth(SkyScene.defaultScene().withViewer(X.times(distance)));
            double expected = Math.asin(RADIUS / distance);
            assertEquals(expected, view.angularRadius(), expected * 1e-10);
            for (double scale : new double[] {0.999, 1.001}) {
                double aim = expected * scale;
                SkyVector q = new SkyVector(-Math.cos(aim), Math.sin(aim), 0);
                assertEquals(scale < 1, Double.isFinite(crossing(view, q, 1)));
                assertTrue(Double.isFinite(crossing(view, q, 1 + 8000 / RADIUS)));
            }
        }
    }

    @Test
    void solarVisibilityFollowsTheSolidDiscsAndTheirDepthOrder() {
        for (double y : new double[] {0, 6371, 12000}) {
            SkyScene scene = SkyScene.defaultScene().withViewer(new SkyVector(-384_400_000, y * 1000, 0));
            List<BodyView> views = scene.view();
            double visibility = SolarVisibility.visibleFraction(sun(views), views);
            if (y == 6371) {
                assertEquals(0.524, visibility, 0.002); // planar circle-area approximation
            } else {
                assertEquals(y == 0 ? 0 : 1, visibility);
            }
        }
        SkyBody sun = new SkyBody(SkyScene.SUN_ID, X.times(1e8), 1e6, null);
        SkyBody behind = new SkyBody(SkyScene.MOON_ID, X.times(2e8), 4e6, null);
        List<BodyView> views = new SkyScene(List.of(sun, behind), SkyVector.ZERO).view();
        assertEquals(1, SolarVisibility.visibleFraction(sun(views), views));

        SkyBody nearMoon = new SkyBody(SkyScene.MOON_ID, X.times(2e7), 1e5, null);
        views = new SkyScene(List.of(sun, nearMoon), SkyVector.ZERO).view();
        assertEquals(0.75, SolarVisibility.visibleFraction(sun(views), views), 1e-4);
    }

    @Test
    void starVisibilityRespondsToAnInFrameSunAndPlanetDaySide() {
        List<SkyVector> towardEarth = squareFrustum(X.times(-1));
        SkyScene day = new SkyScene(List.of(SkyScene.EARTH), X.times(2 * RADIUS), X.times(1e11));
        SkyScene noSun = new SkyScene(day.bodies(), day.viewer(), null);
        SkyScene night = new SkyScene(day.bodies(), day.viewer(), X.times(-1e11));
        SkyExposure empty = SkyExposure.measure(List.of(), towardEarth, 0);
        SkyExposure brightPlanet = SkyExposure.measure(day.view(), towardEarth, 0);
        assertTrue(brightPlanet.starGain() < empty.starGain());
        assertTrue(brightPlanet.exposure() < empty.exposure());
        assertEquals(empty, SkyExposure.measure(noSun.view(), towardEarth, 0));
        assertEquals(empty, SkyExposure.measure(night.view(), towardEarth, 0));
        assertEquals(empty, SkyExposure.measure(day.view(), squareFrustum(X), 0));

        SkyScene sunOnly = new SkyScene(List.of(SkyScene.SUN), SkyVector.ZERO);
        List<SkyVector> towardSun = squareFrustum(X);
        SkyExposure partial = SkyExposure.measure(sunOnly.view(), towardSun, 0.5);
        SkyExposure clear = SkyExposure.measure(sunOnly.view(), towardSun, 1);
        assertTrue(clear.starGain() < partial.starGain());
        assertTrue(partial.starGain() < empty.starGain());
        assertTrue(clear.starGain() > 0, "stars remain visible away from glare");
        assertEquals(empty, SkyExposure.measure(sunOnly.view(), towardSun, 0));
        assertEquals(empty, SkyExposure.measure(sunOnly.view(), towardEarth, 1));
    }

    private static List<SkyVector> squareFrustum(SkyVector forward) {
        return List.of(forward.minus(Y).minus(Z).normalized(), forward.plus(Y).minus(Z).normalized(),
                forward.plus(Y).plus(Z).normalized(), forward.minus(Y).plus(Z).normalized());
    }

    private static BodyView earth(SkyScene scene) {
        return scene.view().stream().filter(v -> v.body().id().equals(SkyScene.EARTH_ID)).findFirst().orElseThrow();
    }

    private static BodyView sun(List<BodyView> views) {
        return views.stream().filter(v -> v.body().id().equals(SkyScene.SUN_ID)).findFirst().orElseThrow();
    }

    private static double diffuse(BodyView view, SkyVector normal) {
        return Math.max(0, normal.dot(view.sunDirection()));
    }

    // CPU reference for the shader lobe, evaluated only against the production scene inputs.
    private static double glint(BodyView view, SkyVector n, SkyVector toViewer, double water) {
        double incoming = diffuse(view, n);
        if (incoming == 0 || water == 0) {
            return 0;
        }
        SkyVector half = view.sunDirection().plus(toViewer).normalized();
        double slope = Math.tan(Math.acos(Math.clamp(n.dot(half), 0, 1)));
        double variance = 0.26 * 0.26;
        double distribution = Math.exp(-slope * slope / variance)
                * Math.pow(1 + slope * slope, 2) / variance;
        double fresnel = 0.02 + 0.98 * Math.pow(1 - half.dot(view.sunDirection()), 5);
        double geometry = 4 * (0.85 * n.dot(toViewer) + 0.15) * (0.85 * incoming + 0.15);
        return 0.5 * water * incoming * distribution * fresnel / geometry;
    }

    // Independent impact parameter and distance to the first positive crossing in Earth radii.
    private static double crossing(BodyView view, SkyVector q, double radius) {
        double offset = q.dot(view.direction()) / view.ratio();
        double halfChord = Math.sqrt(radius * radius
                - Math.pow(q.cross(view.direction()).length() / view.ratio(), 2));
        return offset > halfChord ? offset - halfChord : offset + halfChord;
    }
}
