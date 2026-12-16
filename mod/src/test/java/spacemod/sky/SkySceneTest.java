package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.frames.BodyAxes;
import spacemod.orbit.Vector3;
import spacemod.sky.SkyScene.BodyView;

class SkySceneTest {
    private static final MathContext MC = new MathContext(60);

    private static BodyView of(SkyScene scene, String id) {
        return scene.view().stream().filter(v -> v.body().id().equals(id)).findFirst().orElseThrow();
    }

    private static void assertVec(SkyVector expected, SkyVector actual) {
        assertEquals(expected.x(), actual.x(), 1e-12);
        assertEquals(expected.y(), actual.y(), 1e-12);
        assertEquals(expected.z(), actual.z(), 1e-12);
    }

    /** Independent reference: exact decimal arithmetic, M written out by hand. */
    private static void checkAgainstReference(SkyScene scene, SkyBody body) {
        SkyVector v = scene.viewer();
        BigDecimal dx = new BigDecimal(body.centre().x()).subtract(new BigDecimal(v.x()));
        BigDecimal dy = new BigDecimal(body.centre().y()).subtract(new BigDecimal(v.y()));
        BigDecimal dz = new BigDecimal(body.centre().z()).subtract(new BigDecimal(v.z()));
        BigDecimal d = dx.multiply(dx).add(dy.multiply(dy)).add(dz.multiply(dz)).sqrt(MC);
        // native = (X, Z, -Y)
        double ex = dx.divide(d, MC).doubleValue();
        double ey = dz.divide(d, MC).doubleValue();
        double ez = dy.negate().divide(d, MC).doubleValue();
        double ratio = new BigDecimal(body.radius()).divide(d, MC).doubleValue();
        double expectedRadius = Math.asin(ratio);

        BodyView view = of(scene, body.id());
        double angle = Math.acos(Math.min(1.0,
                ex * view.direction().x() + ey * view.direction().y() + ez * view.direction().z()));
        // acos loses precision near 0, so also compare components.
        assertEquals(ex, view.direction().x(), 1e-9, body.id() + " x");
        assertEquals(ey, view.direction().y(), 1e-9, body.id() + " y");
        assertEquals(ez, view.direction().z(), 1e-9, body.id() + " z");
        assertTrue(angle < 1e-6 || Double.isNaN(angle), body.id() + " direction error " + angle);
        assertEquals(expectedRadius, view.angularRadius(), 1e-6 * expectedRadius, body.id() + " radius");
        assertEquals(d.doubleValue(), view.distance(), 1e-9 * d.doubleValue());
    }

    @Test
    void presetsMatchReference() {
        for (String name : SkyScene.PRESETS.keySet()) {
            SkyScene scene = SkyScene.preset(name);
            for (SkyBody b : scene.bodies()) {
                checkAgainstReference(scene, b);
            }
        }
    }

    @Test
    void viewersNearTheLimitsMatchReference() {
        double far = 1e13;
        SkyVector[] viewers = {
            new SkyVector(0, 0, 6_372_000.0),                     // 1 km over Earth's pole
            new SkyVector(6_372_000.0, 0, 0),
            new SkyVector(0, -384_400_000.0 + 1_738_400.0, 0),    // 1 km over the Moon
            new SkyVector(far, 0, 0),
            new SkyVector(0, -far, 0),
            new SkyVector(0, 0, far),
            new SkyVector(far / Math.sqrt(3), far / Math.sqrt(3), -far / Math.sqrt(3) * 0.999999),
            new SkyVector(1.5e11, 0.9e9, 2e8),                    // near the Sun's side
            new SkyVector(149_597_870_700.0 - 695_701_000.0, 0, 0), // 1 km over the Sun
        };
        for (SkyVector viewer : viewers) {
            SkyScene scene = SkyScene.defaultScene().withViewer(viewer);
            for (SkyBody b : scene.bodies()) {
                checkAgainstReference(scene, b);
            }
        }
    }

    @Test
    void rotationMUsesAllThreeAxes() {
        // A body on each astronomical axis; viewer at the origin-ish via a custom scene.
        SkyBody onX = new SkyBody("t:x", new SkyVector(1e9, 0, 0), 1e3, null);
        SkyBody onY = new SkyBody("t:y", new SkyVector(0, 1e9, 0), 1e3, null);
        SkyBody onZ = new SkyBody("t:z", new SkyVector(0, 0, 1e9), 1e3, null);
        SkyScene scene = new SkyScene(List.of(onX, onY, onZ), SkyVector.ZERO);
        assertVec(new SkyVector(1, 0, 0), of(scene, "t:x").direction());   // +X east
        assertVec(new SkyVector(0, 0, -1), of(scene, "t:y").direction());  // +Y north = -z
        assertVec(new SkyVector(0, 1, 0), of(scene, "t:z").direction());   // +Z up
    }

    @Test
    void underUsesTheSuppliedOrientationAndBodyToViewerDirection() {
        BodyAxes basis = new BodyAxes(new Vector3(0, 1, 0), new Vector3(0, 0, 1),
                new Vector3(1, 0, 0));
        SkyBody body = new SkyBody(SkyScene.EARTH_ID, new SkyVector(100, 200, 300), 10, basis);
        // Body-fixed (2, -2, sqrt(8)) is astronomical (sqrt(8), 2, -2).
        SkyScene scene = new SkyScene(List.of(body), new SkyVector(100 + 10 * Math.sqrt(8), 220, 280));
        var under = scene.under(body);
        assertEquals(45, under.latitudeDegrees(), 1e-12);
        assertEquals(-45, under.longitudeDegrees(), 1e-12);
    }

    @Test
    void reportValuesForLeo() {
        SkyScene scene = SkyScene.preset("leo");
        BodyView sun = of(scene, SkyScene.SUN_ID);
        assertEquals(-90.0, sun.yawDegrees(), 1e-6);
        assertEquals(0.003, sun.pitchDegrees(), 5e-4);
        assertEquals(0.533, sun.angularDiameterDegrees(), 5e-4);
        BodyView earth = of(scene, SkyScene.EARTH_ID);
        assertEquals(90.0, earth.pitchDegrees(), 1e-9);
        assertEquals(140.415, earth.angularDiameterDegrees(), 5e-4);
        BodyView moon = of(scene, SkyScene.MOON_ID);
        assertEquals(0.0, moon.yawDegrees(), 1e-6);
        assertEquals(1.009, moon.pitchDegrees(), 5e-4);
        assertEquals(0.518, moon.angularDiameterDegrees(), 5e-4);
    }

    @Test
    void reportValuesForMoonAndTwoRadii() {
        BodyView earth = of(SkyScene.preset("moon"), SkyScene.EARTH_ID);
        assertEquals(180.0, Math.abs(earth.yawDegrees()), 1e-6);
        assertEquals(0.0, earth.pitchDegrees(), 1e-6);
        assertEquals(1.908, earth.angularDiameterDegrees(), 5e-4);
        assertEquals(60.0, of(SkyScene.preset("two-radii"), SkyScene.EARTH_ID)
                .angularDiameterDegrees(), 1e-9);
    }

    @Test
    void yawAndPitchTurnBackIntoTheDirection() {
        for (String name : SkyScene.PRESETS.keySet()) {
            for (BodyView v : SkyScene.preset(name).view()) {
                double yaw = Math.toRadians(v.yawDegrees());
                double pitch = Math.toRadians(v.pitchDegrees());
                // CORE-02 section 1: (-sin yaw cos pitch, -sin pitch, cos yaw cos pitch)
                assertEquals(v.direction().x(), -Math.sin(yaw) * Math.cos(pitch), 1e-12);
                assertEquals(v.direction().y(), -Math.sin(pitch), 1e-12);
                assertEquals(v.direction().z(), Math.cos(yaw) * Math.cos(pitch), 1e-12);
            }
        }
    }

    @Test
    void drawOrderIsFarthestFirstAndEarthHidesMoonOrderCorrectly() {
        List<BodyView> order = SkyScene.preset("leo").view();
        assertEquals(SkyScene.SUN_ID, order.get(0).body().id());
        assertEquals(SkyScene.EARTH_ID, order.get(2).body().id());
        List<BodyView> nearMoon = SkyScene.preset("moon").view();
        assertEquals(SkyScene.MOON_ID, nearMoon.get(2).body().id());
    }

    @Test
    void sunDirectionIsTowardTheSunInNativeAxes() {
        BodyView earth = of(SkyScene.preset("leo"), SkyScene.EARTH_ID);
        assertVec(new SkyVector(1, 0, 0), earth.sunDirection());
    }

    @Test
    void invalidViewersAreRejected() {
        SkyScene scene = SkyScene.defaultScene();
        double nan = Double.NaN;
        SkyVector[] bad = {
            new SkyVector(nan, 0, 7e6), new SkyVector(0, Double.POSITIVE_INFINITY, 0),
            new SkyVector(0, 0, 6_371_999.0),          // under 1 km over Earth
            new SkyVector(0, 0, 0),                    // inside Earth
            new SkyVector(0, -384_400_000.0, 0),       // inside the Moon
            new SkyVector(149_597_870_700.0, 0, 0),    // inside the Sun
            new SkyVector(1.0000001e13, 0, 0),         // too far
        };
        for (SkyVector v : bad) {
            assertNotNull(SkyScene.rejection(scene.bodies(), v), v.toString());
            assertThrows(IllegalArgumentException.class, () -> scene.withViewer(v));
        }
        assertNull(SkyScene.rejection(scene.bodies(), new SkyVector(0, 0, 6_372_000.0)));
        assertNull(SkyScene.rejection(scene.bodies(), new SkyVector(1e13, 0, 0)));
    }
}
