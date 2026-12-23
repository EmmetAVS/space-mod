package core11mod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R5.4: the mod's CoastingOrbit against HopCoast, and FLY-01 R2. */
class CoastingOrbitTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final long HOP = 2_592_000_000_000L;

    private static List<AstroState> anchors() {
        List<AstroState> out = new ArrayList<>();
        Random g = new Random(Long.parseLong(System.getProperty("core11.seed", "11")) * 31);
        for (String body : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON, BodyCatalog.SUN}) {
            double mu = CATALOG.body(body).mu();
            double radius = CATALOG.body(body).radius();
            for (int i = 0; i < 40; i++) {
                double r = radius * (1.1 + 5 * g.nextDouble());
                double v = Math.sqrt(mu / r) * (i % 4 == 0 ? 0.3 : 0.8 + 0.5 * g.nextDouble());
                double tilt = g.nextDouble() * 3;
                out.add(new AstroState(body, (long) (g.nextDouble() * 1e15), new StateVector(new Vector3(r, 0, 0),
                    new Vector3(10, v * Math.cos(tilt), v * Math.sin(tilt)))));
            }
            out.add(new AstroState(body, 5, new StateVector(new Vector3(radius * 2, 0, 0), Vector3.ZERO)));
        }
        return out;
    }

    private static void same(CoastResult want, CoastingOrbit.Result got, String what) {
        if (want instanceof CoastResult.Success s) {
            assertTrue(got instanceof CoastingOrbit.At, what + ": " + got);
            assertEquals(s.state(), ((CoastingOrbit.At) got).state(), what);
        } else {
            var f = (CoastResult.Failure) want;
            assertTrue(got instanceof CoastingOrbit.Failed, what + ": " + got);
            assertEquals(f.reason(), ((CoastingOrbit.Failed) got).reason(), what);
        }
    }

    @Test
    void stateAtAndAdvanceFollowHopCoast() {
        Random g = new Random(4);
        for (AstroState anchor : anchors()) {
            double mu = CATALOG.body(anchor.body()).mu();
            CoastingOrbit orbit = new CoastingOrbit(anchor, CATALOG);
            AstroState held = anchor;
            assertEquals(held, orbit.anchor());
            long t = anchor.t();
            for (int i = 0; i < 40; i++) {
                t += i % 5 == 0 ? (long) (g.nextDouble() * 3 * HOP) : (long) (g.nextDouble() * HOP / 3) + 1;
                for (long at : new long[] {t, t + 1, t - 12_345, held.t()}) {
                    same(HopCoast.stateAt(held, mu, at), orbit.stateAt(at), "stateAt(" + at + ") from " + held);
                    assertEquals(held, orbit.anchor(), "a query must not move the anchor");
                }
                long now = i % 7 == 3 ? held.t() + HOP : i % 7 == 4 ? held.t() + HOP + 1 : t;
                CoastResult re = HopCoast.reanchor(held, mu, now);
                orbit.advanceTo(now);
                if (re instanceof CoastResult.Success s) {
                    held = s.state();
                }
                assertEquals(held, orbit.anchor(), "advanceTo(" + now + ")");
                t = Math.max(t, now);
            }
        }
    }

    @Test
    void failedAdvanceLeavesTheAnchor() {
        var anchor = new AstroState(BodyCatalog.EARTH, 0,
            new StateVector(new Vector3(7e6, 0, 0), Vector3.ZERO));
        var orbit = new CoastingOrbit(anchor, CATALOG);
        orbit.advanceTo(5 * HOP);
        assertEquals(anchor, orbit.anchor());
        assertTrue(orbit.stateAt(5 * HOP) instanceof CoastingOrbit.Failed);
        assertTrue(orbit.stateAt(0) instanceof CoastingOrbit.At);
    }

    /** FLY-01 R2: a commanded circular orbit, for 30 days, however often it is asked. */
    @Test
    void circularOrbitFollowsTheClosedForm() {
        for (String body : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON}) {
            double mu = CATALOG.body(body).mu();
            double r = CATALOG.body(body).radius() + 400_000;
            double v = Math.sqrt(mu / r);
            double incline = Math.toRadians(51.6);
            var anchor = new AstroState(body, 1000, new StateVector(new Vector3(r, 0, 0),
                new Vector3(0, v * Math.cos(incline), v * Math.sin(incline))));
            var orbit = new CoastingOrbit(anchor, CATALOG);
            var idle = new CoastingOrbit(anchor, CATALOG);
            Random g = new Random(9);
            long t = 1000;
            while (t < 1000 + HOP) {
                t += 1 + (long) (g.nextDouble() * HOP / 200);
                long at = Math.min(t, 1000 + HOP);
                orbit.advanceTo(at);
                var got = ((CoastingOrbit.At) orbit.stateAt(at)).state();
                assertEquals(got, ((CoastingOrbit.At) idle.stateAt(at)).state());
                double angle = Math.sqrt(mu / r / r / r) * ((at - 1000) / 1e6);
                double c = Math.cos(angle);
                double s = Math.sin(angle);
                var p = got.state().position();
                var u = got.state().velocity();
                double off = p.minus(new Vector3(r * c, r * s * Math.cos(incline), r * s * Math.sin(incline))).norm();
                double slip = u.minus(new Vector3(-v * s, v * c * Math.cos(incline), v * c * Math.sin(incline))).norm();
                assertTrue(off <= 1 && slip <= 0.001, body + " at " + at + ": " + off + " m, " + slip + " m/s");
            }
        }
    }

    /** R5.4: no hop or propagation rule of its own. */
    @Test
    void coastingOrbitCallsOnlyHopCoast() throws IOException, java.net.URISyntaxException {
        Path dir = Path.of(CoastingOrbit.class.getProtectionDomain().getCodeSource().getLocation().toURI())
            .resolve("spacemod/coast");
        boolean hop = false;
        try (var files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.getFileName().toString().startsWith("CoastingOrbit")).toList()) {
                String text = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
                assertTrue(!text.contains("spacemod/orbit/KeplerPropagator"), file + " calls the propagator");
                assertTrue(!text.contains("spacemod/motion/ExactPropagation"), file + " propagates on its own");
                hop |= text.contains("spacemod/motion/HopCoast");
            }
        }
        assertTrue(hop, "CoastingOrbit does not use HopCoast");
    }
}
