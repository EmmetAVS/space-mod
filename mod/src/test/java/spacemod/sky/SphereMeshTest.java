package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SphereMeshTest {
    private static final SphereMesh EARTH = SphereMesh.build(SkyScene.EARTH.spinAxis(),
            SkyScene.EARTH.primeMeridian());
    private static final SphereMesh MOON = SphereMesh.build(SkyScene.MOON.spinAxis(),
            SkyScene.MOON.primeMeridian());

    private static String key(SkyVector p) {
        return Math.round(p.x() * 1e6) + "," + Math.round(p.y() * 1e6) + "," + Math.round(p.z() * 1e6);
    }

    @Test
    void meshIsClosed() {
        SphereMesh mesh = EARTH;
        Map<String, Integer> ids = new HashMap<>();
        int[] merged = new int[mesh.vertexCount()];
        for (int i = 0; i < merged.length; i++) {
            merged[i] = ids.computeIfAbsent(key(mesh.normal(i)), k -> ids.size());
        }
        Map<Long, Integer> edges = new HashMap<>();
        for (int q = 0; q < mesh.quadCount(); q++) {
            for (int e = 0; e < 4; e++) {
                int a = merged[q * 4 + e];
                int b = merged[q * 4 + (e + 1) % 4];
                if (a == b) {
                    continue; // degenerate edge at a pole
                }
                edges.merge((long) Math.min(a, b) << 32 | Math.max(a, b), 1, Integer::sum);
            }
        }
        assertTrue(edges.values().stream().allMatch(c -> c == 2), "every edge has two faces");
        // Euler: V - E + F = 2, the pole quads counting as triangles.
        assertEquals(2, ids.size() - edges.size() + mesh.quadCount());
    }

    @Test
    void outlineErrorWithinHalfPercent() {
        SphereMesh mesh = EARTH;
        double minDistance = 1;
        for (int q = 0; q < mesh.quadCount(); q++) {
            SkyVector a = mesh.normal(q * 4), b = mesh.normal(q * 4 + 1);
            SkyVector c = mesh.normal(q * 4 + 2), d = mesh.normal(q * 4 + 3);
            minDistance = Math.min(minDistance, planeDistance(a, b, c));
            minDistance = Math.min(minDistance, planeDistance(a, c, d));
        }
        assertTrue(1 - minDistance < 0.005, "error " + (1 - minDistance));
    }

    private static double planeDistance(SkyVector a, SkyVector b, SkyVector c) {
        SkyVector n = b.minus(a).cross(c.minus(a));
        if (n.length() < 1e-9) {
            return 1; // degenerate (pole)
        }
        return Math.abs(n.normalized().dot(a));
    }

    @Test
    void facesWindCounterClockwiseSeenFromOutside() {
        for (SphereMesh mesh : new SphereMesh[] {EARTH, MOON}) {
            for (int q = 0; q < mesh.quadCount(); q++) {
                SkyVector a = mesh.normal(q * 4), b = mesh.normal(q * 4 + 1);
                SkyVector c = mesh.normal(q * 4 + 2), d = mesh.normal(q * 4 + 3);
                SkyVector centroid = a.plus(b).plus(c).plus(d);
                SkyVector n1 = b.minus(a).cross(c.minus(a));
                SkyVector n2 = c.minus(a).cross(d.minus(a));
                assertTrue(n1.dot(centroid) >= -1e-12 && n2.dot(centroid) >= -1e-12, "quad " + q);
            }
        }
    }

    /** The vertex whose map coordinates are nearest (u, v). */
    private static SkyVector at(SphereMesh mesh, double lonDeg, double latDeg) {
        double u = 0.5 + lonDeg / 360, v = 0.5 - latDeg / 180;
        int best = -1;
        double bestD = 1e9;
        for (int i = 0; i < mesh.vertexCount(); i++) {
            double dist = Math.hypot(mesh.u(i) - u, mesh.v(i) - v);
            if (dist < bestD - 1e-12) {
                bestD = dist;
                best = i;
            }
        }
        assertTrue(bestD < 1e-6, "no vertex at " + lonDeg + "E " + latDeg);
        return mesh.normal(best);
    }

    private static void assertDir(double x, double y, double z, SkyVector actual) {
        assertEquals(x, actual.x(), 1e-6);
        assertEquals(y, actual.y(), 1e-6);
        assertEquals(z, actual.z(), 1e-6);
    }

    @Test
    void earthReferencePointsLandWhereR2Puts() {
        double eps = Math.toRadians(23.439291111);
        // Hand-derived, astronomical -> native (X, Z, -Y):
        // k = (0, sin e, cos e) -> (0, cos e, -sin e); i0 = (1,0,0) -> (1,0,0);
        // j = k x i0 = (0, cos e, -sin e) -> (0, -sin e, -cos e).
        assertDir(0, Math.cos(eps), -Math.sin(eps), at(EARTH, 0, 90));
        assertDir(0, -Math.cos(eps), Math.sin(eps), at(EARTH, 0, -90));
        assertDir(1, 0, 0, at(EARTH, 0, 0));
        assertDir(0, -Math.sin(eps), -Math.cos(eps), at(EARTH, 90, 0));
        assertDir(0, Math.sin(eps), Math.cos(eps), at(EARTH, -90, 0)); // west is the opposite
    }

    @Test
    void moonReferencePointsLandWhereR2Puts() {
        // k = (0,0,1) -> (0,1,0); i0 = (0,1,0) -> (0,0,-1); j = k x i0 = (-1,0,0) -> (-1,0,0).
        assertDir(0, 1, 0, at(MOON, 0, 90));
        assertDir(0, -1, 0, at(MOON, 0, -90));
        assertDir(0, 0, -1, at(MOON, 0, 0));
        assertDir(-1, 0, 0, at(MOON, 90, 0));
    }

    @Test
    void moonNearSideFacesTheEarthOfTheDefaultScene() {
        // From the Moon the Earth is toward astronomical +Y, which is native -z, the 0,0 point.
        SkyVector toEarth = SkyScene.EARTH.centre().minus(SkyScene.MOON.centre()).normalized()
                .toNative();
        SkyVector prime = at(MOON, 0, 0);
        assertEquals(1.0, toEarth.dot(prime), 1e-9);
    }

    @Test
    void seamColumnIsDuplicatedWithMapCoordinates() {
        SkyVector west = at(EARTH, -180, 0);
        SkyVector east = at(EARTH, 180, 0);
        assertEquals(0, west.minus(east).length(), 1e-6);
    }
}
