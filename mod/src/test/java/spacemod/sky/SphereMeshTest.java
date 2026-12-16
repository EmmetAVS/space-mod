package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import spacemod.frames.BodyAxes;
import spacemod.orbit.Vector3;

class SphereMeshTest {
    private static final SphereMesh MESH = SphereMesh.build();

    private static String key(SkyVector p) {
        return Math.round(p.x() * 1e6) + "," + Math.round(p.y() * 1e6) + "," + Math.round(p.z() * 1e6);
    }

    @Test
    void meshIsClosed() {
        SphereMesh mesh = MESH;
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
        SphereMesh mesh = MESH;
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
        for (int q = 0; q < MESH.quadCount(); q++) {
            SkyVector a = MESH.normal(q * 4), b = MESH.normal(q * 4 + 1);
            SkyVector c = MESH.normal(q * 4 + 2), d = MESH.normal(q * 4 + 3);
            SkyVector centroid = a.plus(b).plus(c).plus(d);
            SkyVector n1 = b.minus(a).cross(c.minus(a));
            SkyVector n2 = c.minus(a).cross(d.minus(a));
            assertTrue(n1.dot(centroid) >= -1e-12 && n2.dot(centroid) >= -1e-12, "quad " + q);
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
        SkyVector expected = new SkyVector(x, y, z);
        assertEquals(0, Math.atan2(expected.cross(actual).length(), expected.dot(actual)), 1e-6);
    }

    private static SkyVector drawnAt(SkyBody body, double lon, double lat) {
        float[] m = SkyOrientation.shaderMatrix(body.orientation());
        SkyVector p = at(MESH, lon, lat);
        // GLSL: Orient * Position, with basis vectors stored down the columns.
        return new SkyVector(
                m[0] * p.x() + m[3] * p.y() + m[6] * p.z(),
                m[1] * p.x() + m[4] * p.y() + m[7] * p.z(),
                m[2] * p.x() + m[5] * p.y() + m[8] * p.z());
    }

    @Test
    void earthReferencePointsLandWhereR2Puts() {
        double eps = Math.toRadians(23.439291111);
        // Hand-derived, astronomical -> native (X, Z, -Y):
        // k = (0, sin e, cos e) -> (0, cos e, -sin e); i0 = (1,0,0) -> (1,0,0);
        // j = k x i0 = (0, cos e, -sin e) -> (0, -sin e, -cos e).
        SkyBody earth = SkyScene.EARTH;
        assertDir(0, Math.cos(eps), -Math.sin(eps), drawnAt(earth, 0, 90));
        assertDir(0, -Math.cos(eps), Math.sin(eps), drawnAt(earth, 0, -90));
        assertDir(1, 0, 0, drawnAt(earth, 0, 0));
        assertDir(0, -Math.sin(eps), -Math.cos(eps), drawnAt(earth, 90, 0));
        assertDir(0, Math.sin(eps), Math.cos(eps), drawnAt(earth, -90, 0));
    }

    @Test
    void moonReferencePointsLandWhereR2Puts() {
        // k = (0,0,1) -> (0,1,0); i0 = (0,1,0) -> (0,0,-1); j = k x i0 = (-1,0,0) -> (-1,0,0).
        SkyBody moon = SkyScene.MOON;
        assertDir(0, 1, 0, drawnAt(moon, 0, 90));
        assertDir(0, -1, 0, drawnAt(moon, 0, -90));
        assertDir(0, 0, -1, drawnAt(moon, 0, 0));
        assertDir(-1, 0, 0, drawnAt(moon, 90, 0));
    }

    @Test
    void suppliedPoleCanBeOneTheCatalogEarthNeverHas() {
        BodyAxes basis = new BodyAxes(new Vector3(0, 1, 0), new Vector3(0, 0, 1),
                new Vector3(1, 0, 0));
        SkyBody body = new SkyBody(SkyScene.EARTH_ID, SkyVector.ZERO, 6e6, basis);
        assertDir(0, 0, -1, drawnAt(body, 0, 0));
        assertDir(0, 1, 0, drawnAt(body, 90, 0));
        assertDir(1, 0, 0, drawnAt(body, 0, 90));
    }

    @Test
    void moonNearSideFacesTheEarthOfTheDefaultScene() {
        // From the Moon the Earth is toward astronomical +Y, which is native -z, the 0,0 point.
        SkyVector toEarth = SkyScene.EARTH.centre().minus(SkyScene.MOON.centre()).normalized()
                .toNative();
        SkyVector prime = drawnAt(SkyScene.MOON, 0, 0);
        assertEquals(1.0, toEarth.dot(prime), 1e-9);
    }

    @Test
    void seamColumnIsDuplicatedWithMapCoordinates() {
        SkyVector west = at(MESH, -180, 0);
        SkyVector east = at(MESH, 180, 0);
        assertEquals(0, west.minus(east).length(), 1e-6);
    }
}
