package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.sky.SkyScene.BodyView;

class CraftSkyTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final long DAY = 86_400_000_000L;

    private static SkyScene scene(String body, long t, double x, double y, double z) {
        return CraftSky.scene(CATALOG, new AstroState(body, t,
                new StateVector(new Vector3(x, y, z), Vector3.ZERO)));
    }

    private static BodyView of(SkyScene scene, String id) {
        return scene.view().stream().filter(v -> v.body().id().equals(id)).findFirst().orElseThrow();
    }

    // An independent ephemeris for the expected values: the catalog's elements written out again,
    // with Kepler's equation solved by Newton iteration instead of core's propagator.
    private static SkyVector elliptic(double mu, double a, double e, double i, double node, double peri,
            double m0, long t) {
        double m = Math.toRadians(m0) + Math.sqrt(mu / (a * a * a)) * t / 1e6;
        double ea = m;
        for (int k = 0; k < 60; k++) {
            ea -= (ea - e * Math.sin(ea) - m) / (1 - e * Math.cos(ea));
        }
        double px = a * (Math.cos(ea) - e);
        double py = a * Math.sqrt(1 - e * e) * Math.sin(ea);
        double w = Math.toRadians(peri), o = Math.toRadians(node), inc = Math.toRadians(i);
        double x1 = px * Math.cos(w) - py * Math.sin(w);
        double y1 = px * Math.sin(w) + py * Math.cos(w);
        double y2 = y1 * Math.cos(inc);
        double z2 = y1 * Math.sin(inc);
        return new SkyVector(x1 * Math.cos(o) - y2 * Math.sin(o), x1 * Math.sin(o) + y2 * Math.cos(o), z2);
    }

    private static SkyVector earthFromSun(long t) {
        return elliptic(1.3271244e20 + 3.98600435507e14, 149_597_870_700.0, 0.0167086, 0, 0, 102.9372, 100.46435 - 102.9372, t);
    }

    private static SkyVector moonFromEarth(long t) {
        return elliptic(3.98600435507e14 + 4.902800118e12, 384_400_000.0, 0.0549, 5.145, 125.08, 318.15, 135.27, t);
    }

    private static void check(SkyScene scene, String id, SkyVector centre, double radius) {
        SkyVector offset = centre.minus(scene.viewer());
        double d = offset.length();
        BodyView view = of(scene, id);
        // Native axes written out: (X, Z, -Y).
        assertEquals(offset.x() / d, view.direction().x(), 1e-6, id);
        assertEquals(offset.z() / d, view.direction().y(), 1e-6, id);
        assertEquals(-offset.y() / d, view.direction().z(), 1e-6, id);
        assertEquals(d, view.distance(), 1e-6 * d, id);
        assertEquals(2 * Math.toDegrees(Math.asin(radius / d)), view.angularDiameterDegrees(), 1e-3, id);
    }

    @Test
    void aboutTheEarthAllThreeBodiesAreWhereTheyShouldBe() {
        for (long t : new long[] {0, 3 * DAY + 12_345, 20 * DAY}) {
            SkyScene scene = scene(BodyCatalog.EARTH, t, 2e6, -6e6, 2.5e6);
            check(scene, "spacemod:earth", SkyVector.ZERO, 6_371_008.8);
            check(scene, "spacemod:sun", earthFromSun(t).times(-1), 695_700_000.0);
            check(scene, "spacemod:moon", moonFromEarth(t), 1_737_400.0);
        }
    }

    @Test
    void aboutTheMoonAllThreeBodiesAreWhereTheyShouldBe() {
        for (long t : new long[] {0, 9 * DAY}) {
            SkyScene scene = scene(BodyCatalog.MOON, t, -1e6, 1.2e6, 9e5);
            SkyVector earth = moonFromEarth(t).times(-1);
            check(scene, "spacemod:moon", SkyVector.ZERO, 1_737_400.0);
            check(scene, "spacemod:earth", earth, 6_371_008.8);
            check(scene, "spacemod:sun", earth.minus(earthFromSun(t)), 695_700_000.0);
        }
    }

    @Test
    void theRequestersValuesOverTheEarth() {
        BodyView right = of(scene(BodyCatalog.EARTH, 0, 6_771_008.8, 0, 0), "spacemod:earth");
        assertEquals(90, right.yawDegrees(), 1e-6);
        assertEquals(0, right.pitchDegrees(), 1e-6);
        assertEquals(140.41, right.angularDiameterDegrees(), 0.01);
        assertEquals(0, of(scene(BodyCatalog.EARTH, 0, 0, 6_771_008.8, 0), "spacemod:earth").yawDegrees(), 1e-6);
        assertEquals(-90, of(scene(BodyCatalog.EARTH, 0, -6_771_008.8, 0, 0), "spacemod:earth").yawDegrees(), 1e-6);
    }

    @Test
    void theMoonFromAHundredKilometres() {
        BodyView moon = of(scene(BodyCatalog.MOON, 0, 1_837_400, 0, 0), "spacemod:moon");
        assertEquals(90, moon.yawDegrees(), 1e-6);
        assertEquals(142.02, moon.angularDiameterDegrees(), 0.01);
    }

    @Test
    void theMapsUseTheCraftStatesExactTime() {
        for (long t : new long[] {-DAY, 0, 12_345L, 5 * DAY + 12_345}) {
            SkyScene scene = scene(BodyCatalog.MOON, t, 2e6, 0, 0);
            for (String id : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON}) {
                assertEquals(CATALOG.axes(id, t), of(scene, id).body().orientation());
                assertNotEquals(CATALOG.axes(id, t + 1), of(scene, id).body().orientation());
            }
            assertFalse(of(scene, BodyCatalog.SUN).body().hasMap());
        }
    }

    @Test
    void longitudeUnderAFixedEarthViewerDecreasesByTheSpinIncrement() {
        long later = 3_600_000_000L;
        SkyScene first = scene(BodyCatalog.EARTH, 0, 7e6, 0, 0);
        SkyScene second = scene(BodyCatalog.EARTH, later, 7e6, 0, 0);
        var before = first.under(of(first, BodyCatalog.EARTH).body());
        var after = second.under(of(second, BodyCatalog.EARTH).body());
        assertEquals(0, before.latitudeDegrees(), 1e-9);
        assertEquals(0, before.longitudeDegrees(), 1e-9);
        assertEquals(before.latitudeDegrees(), after.latitudeDegrees(), 1e-9);
        assertEquals(-360.0 * 3_600 / 86_164.0989,
                Math.IEEEremainder(after.longitudeDegrees() - before.longitudeDegrees(), 360),
                1e-6);
    }

    @Test
    void aBodyWithinAKilometreOrAroundTheViewerIsNotDrawn() {
        for (double x : new double[] {6_371_008.8 + 999, 6_000_000}) {
            SkyScene scene = scene(BodyCatalog.EARTH, 0, x, 0, 0);
            assertTrue(scene.bodies().stream().noneMatch(b -> b.id().equals("spacemod:earth")));
            assertEquals(2, scene.bodies().size());
        }
        assertEquals(3, scene(BodyCatalog.EARTH, 0, 6_371_008.8 + 1_001, 0, 0).bodies().size());
    }

    @Test
    void theSunLightsTheOthersEvenWhenItIsNotDrawn() {
        SkyScene scene = scene(BodyCatalog.SUN, 0, 1e8, 0, 0);
        assertTrue(scene.bodies().stream().noneMatch(b -> b.id().equals("spacemod:sun")));
        SkyVector toSun = earthFromSun(0).times(-1);
        SkyVector lit = of(scene, "spacemod:earth").sunDirection();
        double d = toSun.length();
        assertEquals(toSun.x() / d, lit.x(), 1e-6);
        assertEquals(toSun.z() / d, lit.y(), 1e-6);
        assertEquals(-toSun.y() / d, lit.z(), 1e-6);
    }
}
