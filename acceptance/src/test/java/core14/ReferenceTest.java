package core14;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import spacemod.motion.Coast;

/**
 * The suite's Java reference against the generator's states (other formulas, 150 digits), and the
 * engine against the same states without the Java reference in between.
 */
class ReferenceTest {
    record Case(String id, String family, double[] s, double mu, long micros, Big[] r, Big[] v, Big e, Big q,
            Big period, Big close) {}

    static List<Case> cases() throws Exception {
        List<Case> out = new ArrayList<>();
        try (var in = new BufferedReader(new InputStreamReader(
                ReferenceTest.class.getResourceAsStream("/core14/coast.csv"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.startsWith("#") || line.startsWith("id,")) {
                    continue;
                }
                String[] c = line.split(",", -1);
                double[] s = new double[6];
                Big[] x = new Big[10];
                for (int i = 0; i < 6; i++) {
                    s[i] = Double.parseDouble(c[2 + i]);
                }
                for (int i = 0; i < 10; i++) {
                    x[i] = c[10 + i].isEmpty() ? null : Big.of(new BigDecimal(c[10 + i]));
                }
                out.add(new Case(c[0], c[1], s, Double.parseDouble(c[8]), Long.parseLong(c[9]),
                    new Big[] {x[0], x[1], x[2]}, new Big[] {x[3], x[4], x[5]}, x[6], x[7], x[8], x[9]));
            }
        }
        assertEquals(384, out.size(), "suite defect: cases");
        return out;
    }

    private static double apart(Big a, Big b, Big scale) {
        return a.sub(b).abs().div(scale).value();
    }

    private static double apart(Big[] a, Big[] b, Big scale) {
        return Orbit.norm(new Big[] {a[0].sub(b[0]), a[1].sub(b[1]), a[2].sub(b[2])}).div(scale).value();
    }

    /** 1e-40 is 24 orders below R2's limits, and leaves the Java reference its 115 digits less conditioning. */
    @Test
    void javaReferenceAgreesWithTheGenerator() throws Exception {
        double worst = 0;
        int closes = 0;
        for (Case c : cases()) {
            Orbit o = new Orbit(c.s, c.mu);
            Orbit.State at = o.at(BigInteger.valueOf(c.micros));
            Big far = o.r0.max(Orbit.norm(c.r));
            Big fast = o.v0.max(Orbit.norm(c.v));
            worst = Math.max(worst, Math.max(apart(at.r(), c.r, far), apart(at.v(), c.v, fast)));
            worst = Math.max(worst, Math.max(apart(o.e, c.e, Big.ONE), apart(o.q, c.q, o.r0)));
            assertEquals(c.period == null, o.period == null, c.id);
            if (c.period != null) {
                worst = Math.max(worst, apart(o.period, c.period, c.period));
            }
            Big close = o.tooClose(1);
            assertEquals(c.close == null, close == null, c.id + " near-radial");
            if (close != null) {
                closes++;
                worst = Math.max(worst, apart(close, c.close, c.close));
            }
            assertTrue(worst < 1e-40, c.id + ": " + worst);
        }
        assertTrue(closes >= 10, "suite defect: near-radial instants " + closes);
        Checks.report("reference.txt", "largest relative difference between the two references: " + worst);
    }

    /** Going to t and back again, and energy and angular momentum there. */
    @Test
    void javaReferenceKeepsItsOwnInvariants() {
        Random g = Paths.rng("invariants", 0);
        for (int i = 0; i < 400; i++) {
            Orbit o = Paths.draw(g, i % 4, Paths.Family.values()[i % 7]);
            if (o == null) {
                continue;
            }
            Orbit.State at = o.at(BigInteger.valueOf(Paths.elapsed(g, o)));
            Big v2 = Orbit.dot(at.v(), at.v()).div(o.bmu);
            Big far = Big.TWO.div(at.distance());
            assertTrue(apart(far.sub(v2), o.alpha, far.add(Big.TWO.div(o.r0))) < 1e-45, "energy: " + Paths.describe(o));
            Big[] r = at.r();
            Big[] v = at.v();
            Big x = r[1].mul(v[2]).sub(r[2].mul(v[1]));
            Big y = r[2].mul(v[0]).sub(r[0].mul(v[2]));
            Big z = r[0].mul(v[1]).sub(r[1].mul(v[0]));
            Big p = Orbit.dot(new Big[] {x, y, z}, new Big[] {x, y, z}).div(o.bmu);
            assertTrue(apart(p, o.p, o.p) < 1e-30, "angular momentum: " + Paths.describe(o));
        }
    }

    /**
     * Fast paths that almost meet the centre: the time that the classical anomalies give for the solver's state is
     * the time asked for, and its energy is that of the anchor.
     */
    @Test
    void javaReferenceReturnsTheTimeOnNearRadialEscapes() {
        double worst = 0;
        int fastest = 0;
        for (int i = 0; i < 4000; i++) {
            Random g = Paths.rng("near-radial escapes", i);
            double mu = i % 2 == 0 ? Paths.mu(i / 2 % 3) : Paths.log(g, 1e-2, 2e20);
            double r = Paths.log(g, Math.max(10, Math.cbrt(1e4 * mu)) * 1.0001, 1.49e13);
            double[] s = Paths.state(g, mu, r, r / Paths.log(g, 1e2, 1e18), -Paths.log(g, 1e-3, 8.9), g.nextBoolean() ? 1 : -1);
            if (s == null) {
                continue;
            }
            Orbit o = new Orbit(s, mu);
            if (o.radial || o.period != null) {
                continue;
            }
            // k = r v^2 / mu; the state's own size in hyperbolic angle grows as its square root.
            fastest += o.r0.mul(o.v0.sq()).div(o.bmu).value() > 1e17 ? 1 : 0;
            Big t = Orbit.seconds(BigInteger.valueOf(Paths.elapsed(g, o)));
            Orbit.State at = o.after(t);
            Big v2 = Orbit.dot(at.v(), at.v()).div(o.bmu);
            Big far = Big.TWO.div(at.distance());
            worst = Math.max(worst, apart(o.elapsed(at), t, t.abs().max(o.periapsis(0).abs())));
            worst = Math.max(worst, apart(far.sub(v2), o.alpha, far.add(Big.TWO.div(o.r0)).add(o.alpha.abs())));
            assertTrue(worst < 1e-40, worst + ": " + Paths.describe(o) + " after " + t + " s");
        }
        assertTrue(fastest >= 100, "suite defect: only " + fastest + " with k above 1e17");
    }

    /** R2 on the generator's own states. */
    @Test
    void engineAgreesWithTheGenerator() throws Exception {
        Map<String, Checks.Worst> worst = new TreeMap<>();
        var bad = new Checks.Failures();
        for (Case c : cases()) {
            Orbit o = new Orbit(c.s, c.mu);
            if (o.supported(1e-9) != 1) {
                continue;
            }
            long from = c.micros < 0 ? 0 : -c.micros / 3;       // both signs of the anchor's instant
            Coast coast = Paths.coast(o, from);
            Checks.Measure m = Checks.supported(o, from, from + c.micros, coast.at(from + c.micros), bad);
            if (m != null) {
                worst.computeIfAbsent(c.family, k -> new Checks.Worst()).add(m);
                double[] x = Paths.six(((spacemod.motion.CoastResult.Success) coast.at(from + c.micros)).state().state());
                double limit = 0.01 + 1e-14 * o.r0.max(Orbit.norm(c.r)).value();
                if (!(Orbit.error(c.r, x, 0) <= limit)) {
                    bad.add("R2 against the generator: " + c.id);
                }
            }
        }
        var text = new StringBuilder();
        worst.forEach((k, w) -> text.append(k + ": " + w.count + " states, position " + w.position + ", velocity "
            + w.velocity + " of the limit\n"));
        Checks.report("generator.txt", text.toString());
        bad.check("R2 on the generator's states");
        assertEquals(8, worst.size());
    }
}
