package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.motion.CoastCases.Case;
import spacemod.motion.CoastCases.Family;
import spacemod.orbit.FailureReason;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** CORE-14 R2: the error of a coast against the exact motion, at any elapsed time. */
@SuppressWarnings("deprecation") // the former 30-day hops
class CoastAccuracyTest {
    private record Hit(double ratio, String what, boolean refused) {}

    private static Hit measure(Case c, long anchor, long t) {
        CoastResult result = c.coast(anchor).at(t);
        if (result instanceof CoastResult.Failure failure) {
            assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, failure.reason(), () -> c + " " + t);
            return new Hit(-1, "", true);
        }
        CoastResult.Success ok = (CoastResult.Success) result;
        assertTrue(ok.accuracyGuaranteed(), () -> "not guaranteed: " + c);
        StateVector out = ok.state().state();
        double d = out.position().norm();
        if (d * Math.sqrt(d / c.mu()) < 100) {
            return new Hit(-1, "", false);
        }
        double ratio = c.reference().at(anchor, t).overLimit(c.start(), out);
        return new Hit(Double.isNaN(ratio) ? Double.POSITIVE_INFINITY : ratio, c + " from " + anchor + " to " + t,
                false);
    }

    private static void sweep(int perFamily, long seed) {
        StringBuilder report = new StringBuilder();
        boolean good = true;
        for (Family family : Family.values()) {
            Hit[] hits = LongStream.range(0, perFamily).parallel().mapToObj(i -> {
                SplittableRandom g = new SplittableRandom(seed + 1000 * i + family.ordinal());
                Case c = CoastCases.random(g, family);
                long elapsed = CoastCases.elapsed(g, c);
                long anchor = elapsed > 0 ? g.nextLong(1L << 40) : 0;
                return measure(c, anchor, Math.min(Long.MAX_VALUE - anchor, elapsed) + anchor);
            }).toArray(Hit[]::new);
            Hit worst = Arrays.stream(hits).max(Comparator.comparingDouble(Hit::ratio)).orElseThrow();
            long measured = Arrays.stream(hits).filter(h -> h.ratio >= 0).count();
            report.append(String.format("%-16s n=%d refused=%d worst=%.4f%n", family, measured,
                    Arrays.stream(hits).filter(Hit::refused).count(), worst.ratio));
            assertTrue(measured > perFamily / 10, () -> family + " measured almost nothing");
            if (worst.ratio > 0.25) {
                good = false;
                report.append("    ").append(worst.what).append(System.lineSeparator());
            }
        }
        System.out.print(report);
        // The limit is 1. Far less is expected, so a rise shows before it becomes a failure.
        assertTrue(good, report::toString);
    }

    @Test
    void everyFamilyAtAnyElapsedTime() {
        sweep(400, 14);
    }

    @Test
    @Tag("slow")
    void everyFamilyAtAnyElapsedTimeLarge() {
        sweep(20_000, 1_000_003);
    }

    /** Keeps the changes that make the worst of some random cases worse. */
    @Test
    @Tag("slow")
    void targetedSearch() {
        for (Family family : Family.values()) {
            if (family == Family.PARABOLIC) {
                continue; // a change would no longer be a parabola
            }
            Hit worst = LongStream.range(0, 60).parallel().mapToObj(i -> {
                SplittableRandom g = new SplittableRandom(7_000 + 100 * i + family.ordinal());
                Case at = null;
                long time = 0;
                Hit best = new Hit(-1, "", false);
                for (int k = 0; k < 150; k++) {
                    Case c = CoastCases.random(g, family);
                    long t = CoastCases.elapsed(g, c);
                    Hit h = measure(c, 0, t);
                    if (h.ratio > best.ratio) {
                        best = h;
                        at = c;
                        time = t;
                    }
                }
                for (int k = 0; k < 600 && at != null; k++) {
                    double size = Math.pow(10, -1 - 14 * g.nextDouble());
                    StateVector s = at.start();
                    Case c = new Case(new StateVector(nudge(g, s.position(), size), nudge(g, s.velocity(), size)),
                            at.mu(), at.scaleAtPeriapsis());
                    double r = c.start().position().norm();
                    double v = c.start().velocity().norm();
                    double e = Math.sqrt(Math.max(0, 1 - (2 / r - v * v / c.mu())
                            * Math.pow(c.start().position().cross(c.start().velocity()).norm(), 2) / c.mu()));
                    if (r < 10.001 || r > 1.4999e13 || r * Math.sqrt(r / c.mu()) < 100.001 || e > 9.99) {
                        continue;
                    }
                    double shift = (g.nextDouble() - 0.5) * size * (double) time;
                    long t = Math.max(-CoastCases.LIMIT, Math.min(CoastCases.LIMIT,
                            time + (g.nextBoolean() ? (long) shift : g.nextLong(-3, 4))));
                    Hit h = t == 0 ? best : measure(c, 0, t);
                    if (h.ratio > best.ratio) {
                        best = h;
                        at = c;
                        time = t;
                    }
                }
                return best;
            }).max(Comparator.comparingDouble(Hit::ratio)).orElseThrow();
            System.out.printf("%-16s targeted worst=%.4f %s%n", family, worst.ratio, worst.what);
            assertTrue(worst.ratio <= 0.5, () -> family + " " + worst);
        }
    }

    private static Vector3 nudge(SplittableRandom g, Vector3 v, double size) {
        double n = v.norm() * size;
        return new Vector3(v.x() + (g.nextDouble() - 0.5) * n, v.y() + (g.nextDouble() - 0.5) * n,
                v.z() + (g.nextDouble() - 0.5) * n);
    }

    /** The error is the same after one year and at the clock limit, unlike that of 30-day hops. */
    @Test
    void theErrorDoesNotRiseWithTime() {
        double[][] orbits = { // μ, periapsis, eccentricity
            {CoastCases.EARTH, 6_771_000, 0}, {CoastCases.EARTH, 6_771_000, 0.72}, {CoastCases.EARTH, 6_571_000, 0.99},
            {CoastCases.MOON, 1_837_400, 0.01}, {CoastCases.SUN, 1.4959787e11, 0.0167}, {CoastCases.SUN, 7.5e9, 0.98}};
        long[] years = {1, 1000, 100_000, 146_000};
        SplittableRandom g = new SplittableRandom(5);
        double hopsWorst = 0;
        for (double[] o : orbits) {
            for (long y : years) {
                double metres = 0;
                double allowed = 0;
                for (int i = 0; i < 12; i++) {
                    Case c = new Case(CoastCases.conic(g, o[0], o[1], o[2], 6 * g.nextDouble() - 3), o[0], 0);
                    long t = y * CoastCases.YEAR + g.nextLong(CoastCases.YEAR / 100);
                    StateVector out = assertInstanceOf(CoastResult.Success.class, c.coast(0).at(t)).state().state();
                    CoastReference ref = c.reference().at(0, t);
                    metres = Math.max(metres, ref.positionError(out.position()));
                    double far = Math.max(c.start().position().norm(), ref.distance());
                    allowed = Math.max(allowed, 1e-14 * far);
                    if (y == 1 && i < 3) {
                        CoastResult hops = HopCoast.stateAt(c.coast(0).anchor(), c.mu(), t);
                        hopsWorst = Math.max(hopsWorst, ref.positionError(((CoastResult.Success) hops).state()
                                .state().position()) / (1e-14 * far));
                    }
                }
                assertTrue(metres <= allowed, () -> Arrays.toString(o) + " after " + y + " years");
            }
        }
        assertTrue(hopsWorst > 1, "30-day hops pass this test too, after only a year: " + hopsWorst);
    }

    /** The reference agrees with those of tools/reference, which come from other formulas. */
    @Test
    void theReferenceAgreesWithAnIndependentOne() throws Exception {
        int rows = 0;
        try (var in = CoastAccuracyTest.class.getResourceAsStream("/reference/envelope.csv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().skip(1).toList()) {
                String[] f = line.split(",");
                if (rows++ % 10 != 0) {
                    continue;
                }
                double[] x = Arrays.stream(f, 1, 15).mapToDouble(Double::parseDouble).toArray();
                StateVector s = new StateVector(new Vector3(x[1], x[2], x[3]), new Vector3(x[4], x[5], x[6]));
                CoastReference ref = new CoastReference(s, x[0]).after(new BigDecimal(x[7]));
                assertTrue(ref.positionError(new Vector3(x[8], x[9], x[10])) <= 2e-16 * ref.distance(), line);
                assertTrue(ref.velocityError(new Vector3(x[11], x[12], x[13])) <= 2e-16 * ref.speed(), line);
            }
        }
        assertTrue(rows > 500, "rows " + rows);
    }

    @Test
    void theAnchorItselfIsReturnedUntouched() {
        SplittableRandom g = new SplittableRandom(9);
        for (Family family : Family.values()) {
            Case c = CoastCases.random(g, family);
            AstroState anchor = new AstroState("body", -77, c.start());
            Coast coast = Coast.of(anchor, c.mu());
            assertEquals(anchor, assertInstanceOf(CoastResult.Success.class, coast.at(-77)).state());
        }
    }
}
