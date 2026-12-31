package core14;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** R8's comparison with the previous build and R9, against core as it was on main at approval. */
@Timeout(1200)
class EarlierTest {
    private static core14.earlier.orbit.StateVector old(double[] s) {
        return new core14.earlier.orbit.StateVector(new core14.earlier.orbit.Vector3(s[0], s[1], s[2]),
            new core14.earlier.orbit.Vector3(s[3], s[4], s[5]));
    }

    private static StateVector now(double[] s) {
        return new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5]));
    }

    /** Records print every component exactly, NaN and signed zeros included. */
    private static String text(Object o) {
        return o.toString().replace("core14.earlier.", "spacemod.");
    }

    /** A state from anywhere: the supported range, just past it, or finite numbers of any size. */
    private static double[] state(Random g, double mu) {
        double[] s = null;
        while (s == null) {
            double r = Paths.log(g, 5, 3e13);
            double f = switch (g.nextInt(4)) {
                case 0 -> Paths.log(g, 1e-12, 1);
                case 1 -> 1 - Paths.log(g, 1e-9, 0.9);
                case 2 -> -Paths.log(g, 1e-9, 12);
                default -> 0;
            };
            s = Paths.state(g, mu, r, r / (1 + Paths.log(g, 1e-6, g.nextInt(3) == 0 ? 1e8 : 100)), f, g.nextBoolean() ? 1 : -1);
        }
        if (g.nextInt(50) == 0) {
            s[g.nextInt(6)] *= Math.pow(10, g.nextInt(300) - 150);
        }
        return s;
    }

    private static double mu(Random g) {
        return g.nextInt(3) == 0 ? Paths.log(g, 1e-3, 1e21) : Paths.mu(g.nextInt(3));
    }

    @Test
    void thePropagatorsComputeWhatTheyDid() {
        IntStream.range(0, Paths.count(200_000)).parallel().forEach(i -> {
            Random g = Paths.rng("propagators", i);
            double mu = mu(g);
            double[] s = state(g, mu);
            double seconds = (g.nextBoolean() ? 1 : -1) * Paths.log(g, 1e-6, 1e9);
            String where = "mu=" + mu + " s=" + List.of(s[0], s[1], s[2], s[3], s[4], s[5]);
            assertEquals(text(new core14.earlier.orbit.KeplerPropagator().propagate(old(s), mu, seconds)),
                text(new KeplerPropagator().propagate(now(s), mu, seconds)), "KeplerPropagator, " + seconds + " s: " + where);
            long micros = g.nextInt(4) == 0 ? g.nextLong() : (long) (seconds * 1e6);
            assertEquals(text(core14.earlier.motion.ExactPropagation.propagate(old(s), mu, micros)),
                text(ExactPropagation.propagate(now(s), mu, micros)), "ExactPropagation, " + micros + " us: " + where);
        });
    }

    @Test
    @SuppressWarnings("deprecation")
    void hopCoastComputesWhatItDid() {
        IntStream.range(0, Paths.count(20_000)).parallel().forEach(i -> {
            Random g = Paths.rng("hops", i);
            double mu = mu(g);
            double[] s = state(g, mu);
            long from = g.nextBoolean() ? 0 : g.nextInt(1_000_000_000);
            long t = from + (long) (g.nextDouble() * 6 * Paths.HOP) + (g.nextInt(3) == 0 ? Paths.HOP : 0);
            var before = new core14.earlier.frames.AstroState("spacemod:body", from, old(s));
            var after = new AstroState("spacemod:body", from, now(s));
            assertEquals(text(core14.earlier.motion.HopCoast.stateAt(before, mu, t)), text(HopCoast.stateAt(after, mu, t)));
            assertEquals(text(core14.earlier.motion.HopCoast.reanchor(before, mu, t)), text(HopCoast.reanchor(after, mu, t)));
        });
        assertEquals(core14.earlier.motion.HopCoast.HOP_MICROS, HopCoast.HOP_MICROS);
    }

    @Test
    void theCatalogComputesWhatItDid() {
        var before = new core14.earlier.bodies.BodyCatalog();
        var after = new BodyCatalog();
        assertEquals(text(before.bodies()), text(after.bodies()));
        IntStream.range(0, Paths.count(100_000)).parallel().forEach(i -> {
            Random g = Paths.rng("catalog", i);
            long t = switch (i % 4) {
                case 0 -> (long) Paths.log(g, 1, Long.MAX_VALUE / 2);
                case 1 -> (long) (g.nextDouble() * Paths.LIMIT);
                case 2 -> Long.MAX_VALUE - g.nextInt(1000);
                default -> (long) (g.nextDouble() * 300 * Paths.YEAR);
            };
            for (String body : Paths.BODIES) {
                if (!body.equals(BodyCatalog.SUN)) {
                    // BODY-03 R2 replaces the comparison with the earlier build's states.
                    var want = (spacemod.orbit.PropagationResult.Success) spacemod.motion.ExactPropagation.propagate(
                        after.state(body, BodyCatalog.EPOCH_UT), after.orbitMu(body), t - BodyCatalog.EPOCH_UT);
                    assertEquals(text(want.state()), text(after.state(body, t)), body + " at " + t);
                }
                if (body.equals(BodyCatalog.MOON)) {
                    moonAxes(after, t);
                } else {
                    assertEquals(text(before.axes(body, t)), text(after.axes(body, t)), body + " axes at " + t);
                }
            }
            var earth = after.state(BodyCatalog.EARTH, t);
            var moon = after.state(BodyCatalog.MOON, t);
            var both = after.stateRelativeTo(BodyCatalog.MOON, BodyCatalog.SUN, t);
            assertEquals(text(moon.position().plus(earth.position())), text(both.position()), "moon about sun at " + t);
            assertEquals(text(moon.velocity().plus(earth.velocity())), text(both.velocity()), "moon about sun at " + t);
        });
    }

    /**
     * BODY-03 R3's rate with BODY-02 R1's start and pole, to BODY-02 R2's 1e-9 rad up to 10^15 us.
     * Beyond that no accuracy is stated; four ulps of the angle turned are allowed there.
     */
    private static void moonAxes(BodyCatalog catalog, long t) {
        double a = 384_400_000.0;
        double rate = Math.sqrt(catalog.orbitMu(BodyCatalog.MOON) / (a * a * a));
        double turned = rate * (t / 1e6);
        double angle = Math.toRadians((125.08 + 318.15 + 135.27 + 180) % 360) + turned;
        var got = catalog.axes(BodyCatalog.MOON, t);
        double tolerance = 1e-9 + (Math.abs(t) > 1_000_000_000_000_000L ? Math.abs(turned) * 0x1p-50 : 0);
        var prime = new spacemod.orbit.Vector3(Math.cos(angle), Math.sin(angle), 0);
        var pole = new spacemod.orbit.Vector3(0, 0, 1);
        assertTrue(got.primeMeridian().minus(prime).norm() <= tolerance, "moon prime meridian at " + t);
        assertTrue(got.east().minus(pole.cross(prime)).norm() <= tolerance, "moon east at " + t);
        assertEquals(text(pole), text(got.pole()), "moon pole at " + t);
    }

    /**
     * R8: within 30 days of a saved state the craft is where the previous build put it, to within
     * CORE-01's limit (without the part for the conditioning of the case, which these orbits do not
     * need) and R2's. The report puts the largest differences beside the spec's table.
     */
    @Test
    void existingOrbitsHardlyMove() {
        double[][] table = {{1.6e-3, 5.3e-3}, {0.03e-3, 0.2e-3}, {0.01e-3, 0.04e-3}};
        var text = new StringBuilder();
        for (int body = 0; body < 3; body++) {
            for (int kind = 0; kind < 2; kind++) {
                int b = body;
                int k = kind;
                double mu = Paths.mu(body);
                double worst = IntStream.range(0, Paths.count(100_000)).parallel().mapToDouble(i -> {
                    Random g = Paths.rng("existing " + b + " " + k, i);
                    double e = k == 0 ? 0.72 * g.nextDouble() : 0.72 + 0.27 * g.nextDouble();
                    double q = Paths.radius(b) * Paths.log(g, 1.01, b == 0 ? 1000 : 60);
                    double[] s = Paths.state(g, mu, q * (1 + ((1 + e) / (1 - e) - 1) * g.nextDouble()), q, 1 - e, g.nextBoolean() ? 1 : -1);
                    if (s == null) {
                        return 0;
                    }
                    long t = (long) (g.nextDouble() * Paths.HOP);
                    var before = core14.earlier.motion.HopCoast.stateAt(new core14.earlier.frames.AstroState("spacemod:body", 0, old(s)), mu, t);
                    var after = Coast.of(new AstroState("spacemod:body", 0, now(s)), mu).at(t);
                    var x = ((core14.earlier.motion.CoastResult.Success) before).state().state().position();
                    double[] y = Paths.six(((CoastResult.Success) after).state().state());
                    double off = SmoothnessTest.norm(x.x() - y[0], x.y() - y[1], x.z() - y[2]);
                    double a = q / (1 - e);
                    double turns = t / 1e6 / (2 * Math.PI * Math.sqrt(a * a * a / mu));
                    double far = a * (1 + e);
                    double limit = 0.01 * Math.min(100, Math.max(1, turns)) + 0.01 + 2e-14 * far;
                    assertTrue(off <= limit, "R8: " + off + " m apart, limit " + limit + ", mu=" + mu + " at " + t);
                    return off;
                }).max().orElseThrow();
                text.append(String.format(Locale.ROOT, "%s, eccentricity %s: %.3g mm (spec's table %.3g mm)%n",
                    Paths.GROUPS[body], kind == 0 ? "below 0.72" : "0.72 to 0.99", 1000 * worst, 1000 * table[body][kind]));
            }
        }
        Checks.report("existing-orbits.txt", text.toString());
    }
}
