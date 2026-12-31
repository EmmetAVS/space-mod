package body03;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.motion.ExactPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Acceptance criterion 1: R1 and R2. */
class MotionTest {
    @Test
    void orbitParameterValues() {
        assertEquals(B.MU_EARTH + B.MU_MOON, B.orbitMu(B.MOON));
        assertEquals(B.MU_SUN + B.MU_EARTH, B.orbitMu(B.EARTH));
        assertEquals(4.03503235625e14, B.orbitMu(B.MOON));
        assertEquals(1.327128386004355e20, B.orbitMu(B.EARTH));
        assertEquals(B.MU_SUN, B.CATALOG.body(B.SUN).mu());
        assertEquals(B.MU_EARTH, B.CATALOG.body(B.EARTH).mu());
        assertEquals(B.MU_MOON, B.CATALOG.body(B.MOON).mu());
        assertEquals(2_357_389.941, period(B.A_MOON, B.orbitMu(B.MOON)), 5e-4);
        assertEquals(31_558_148.6, period(B.A_EARTH, B.orbitMu(B.EARTH)), 5e-2);
    }

    private static double period(double a, double mu) {
        return 2 * Math.PI * Math.sqrt(a * a * a / mu);
    }

    @Test
    void orbitParameterErrors() {
        assertThrows(IllegalArgumentException.class, () -> B.CATALOG.orbitMu(B.SUN));
        assertThrows(IllegalArgumentException.class, () -> B.CATALOG.orbitMu("spacemod:vulcan"));
        assertThrows(IllegalArgumentException.class, () -> B.CATALOG.orbitMu(""));
        assertThrows(NullPointerException.class, () -> B.CATALOG.orbitMu(null));
    }

    /** BODY-01 R4's elements and R7's tolerances at the epoch, about the orbit parameter. */
    @Test
    void elementsAtTheEpoch() {
        check(B.EARTH, B.A_EARTH, B.E_EARTH, 0);
        check(B.MOON, B.A_MOON, B.E_MOON, 5.145);
    }

    private static void check(String id, double a, double e, double inclination) {
        double mu = B.orbitMu(id);
        StateVector s = B.CATALOG.state(id, 0);
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        double radius = r.norm();
        double energy = v.dot(v) / 2 - mu / radius;
        assertEquals(a, -mu / (2 * energy), a * 1e-9, id + " semimajor axis");
        Vector3 h = r.cross(v);
        Vector3 ecc = v.cross(h).scale(1 / mu).minus(r.scale(1 / radius));
        assertEquals(e, ecc.norm(), 1e-9, id + " eccentricity");
        assertEquals(inclination, Math.toDegrees(Math.acos(h.z() / h.norm())), 1e-6, id + " inclination");
        double nu = Math.atan2(h.cross(ecc).dot(r) / h.norm(), ecc.dot(r));
        assertEquals(a * (1 - e * e) / (1 + e * Math.cos(nu)), radius, radius * 1e-9);
        long period = Math.round(period(a, mu) * 1e6);
        double least = Double.MAX_VALUE;
        double most = 0;
        for (int i = 0; i <= 200_000; i++) {
            double d = B.CATALOG.state(id, period / 200_000 * i).position().norm();
            least = Math.min(least, d);
            most = Math.max(most, d);
        }
        assertEquals(a * (1 - e), least, a * 1e-6);
        assertEquals(a * (1 + e), most, a * 1e-6);
        assertTrue(B.CATALOG.state(id, period).position().minus(r).norm() <= a * 1e-6, id + " period");
    }

    /**
     * Against the decimal reference. BODY-01 R7's relative 1e-9 covers the anchor; beyond it an
     * anchor whose semimajor axis is off by up to about 20 eps drifts in phase by 1.5 times that
     * times the angle travelled, n t, so 32 eps n t is added.
     */
    @Test
    void positionsAgainstTheReference() throws IOException {
        List<String> bad = new ArrayList<>();
        int count = 0;
        double worst = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                MotionTest.class.getResourceAsStream("/body03/states.csv")), StandardCharsets.UTF_8))) {
            in.readLine();
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                String[] f = line.split(",");
                String id = "earth".equals(f[0]) ? B.EARTH : B.MOON;
                long t = Long.parseLong(f[1]);
                double a = "earth".equals(f[0]) ? B.A_EARTH : B.A_MOON;
                double n = Math.sqrt(B.orbitMu(id) / (a * a * a));
                double tol = 1e-9 + 32 * B.EPS * n * Math.abs(t / 1e6);
                StateVector got = B.CATALOG.state(id, t);
                double dr = got.position().minus(B.v(num(f[2]), num(f[3]), num(f[4]))).norm() / a;
                double dv = got.velocity().minus(B.v(num(f[5]), num(f[6]), num(f[7]))).norm() / (a * n);
                worst = Math.max(worst, Math.max(dr, dv) / tol);
                if (!(dr <= tol && dv <= 2 * tol)) {
                    bad.add(id + " t=" + t + " relative position " + dr + ", velocity " + dv + ", limit " + tol);
                }
                count++;
            }
        }
        System.out.println("BODY-03 reference: " + count + " states, worst fraction of limit " + worst);
        assertEquals(644, count);
        assertTrue(bad.isEmpty(), bad.size() + " states off, first " + bad.subList(0, Math.min(5, bad.size())));
    }

    private static double num(String s) {
        return Double.parseDouble(s);
    }

    @Test
    void statesAreExactPropagationFromTheEpoch() {
        Random g = B.rng("r2");
        for (String id : new String[] {B.EARTH, B.MOON}) {
            StateVector anchor = B.CATALOG.state(id, 0);
            double mu = B.orbitMu(id);
            List<Long> times = new ArrayList<>(List.of(0L, 1L, -1L, 30 * B.DAY, 30 * B.DAY + 1, 1L << 53,
                (1L << 53) + 1, 1L << 62, Long.MAX_VALUE, Long.MAX_VALUE - 1, Long.MIN_VALUE));
            for (int i = 0; i < 5000; i++) {
                times.add(B.logMicros(g, 1, 9.2e18) * (i % 5 == 0 ? -1 : 1));
                times.add((long) (g.nextDouble() * 9.2e18));
                times.add((long) (g.nextDouble() * 300 * B.YEAR));
            }
            for (long t : times) {
                PropagationResult want = ExactPropagation.propagate(anchor, mu, t);
                assertTrue(want instanceof PropagationResult.Success, id + " t=" + t + " " + want);
                assertEquals(((PropagationResult.Success) want).state().toString(),
                    B.CATALOG.state(id, t).toString(), id + " t=" + t);
            }
        }
    }

    @Test
    void theSunStaysAtZeroAndAncestorStatesAdd() {
        Random g = B.rng("sun");
        for (int i = 0; i < 5000; i++) {
            long t = i == 0 ? Long.MAX_VALUE : B.logMicros(g, 1, 9.2e18);
            StateVector sun = B.CATALOG.state(B.SUN, t);
            assertEquals(0.0, sun.position().norm());
            assertEquals(0.0, sun.velocity().norm());
            StateVector earth = B.CATALOG.state(B.EARTH, t);
            StateVector moon = B.CATALOG.state(B.MOON, t);
            StateVector both = B.CATALOG.stateRelativeTo(B.MOON, B.SUN, t);
            assertTrue(both.position().minus(moon.position().plus(earth.position())).norm() <= 1.0);
            assertTrue(both.velocity().minus(moon.velocity().plus(earth.velocity())).norm() <= 1e-9);
        }
    }
}
