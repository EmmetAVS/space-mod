package core14;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.FailureReason;

/** Acceptance criterion 2 (R1 and R3's flag) and the determinism of R1. */
@Timeout(1200)
class CoastTest {
    private static final double EARTH = Paths.mu(1);
    private static final double[] LOW = {7e6, 0, 0, 0, 7546, 100};

    private static AstroState anchor(long t, double... s) {
        return Paths.anchor("spacemod:body", t, s);
    }

    private static void fails(FailureReason reason, CoastResult r, String what) {
        assertEquals(reason, assertInstanceOf(CoastResult.Failure.class, r, what).reason(), what);
    }

    @Test
    void theApiIsTheSpecs() throws Exception {
        assertTrue(Modifier.isFinal(Coast.class.getModifiers()) && Modifier.isPublic(Coast.class.getModifiers()));
        var of = Coast.class.getMethod("of", AstroState.class, double.class);
        assertTrue(Modifier.isStatic(of.getModifiers()));
        assertEquals(Coast.class, of.getReturnType());
        assertEquals(AstroState.class, Coast.class.getMethod("anchor").getReturnType());
        assertEquals(CoastResult.class, Coast.class.getMethod("at", long.class).getReturnType());
        assertThrows(NullPointerException.class, () -> Coast.of(null, EARTH));
        AstroState a = anchor(5, LOW);
        assertEquals(a, Coast.of(a, EARTH).anchor());
        var s = (CoastResult.Success) Coast.of(a, EARTH).at(17);
        assertEquals("spacemod:body", s.state().body());
        assertEquals(17, s.state().t());
    }

    /** Every anchor, sensible or not, is returned bit for bit at its own instant. */
    @Test
    void theAnchorsOwnInstant() {
        // AstroState itself refuses numbers that are not finite.
        double[] odd = {0, -0.0, 1, -7e6, Double.MIN_VALUE, -Double.MAX_VALUE, 1e-300, 1e200};
        double[] mus = {EARTH, 0, -0.0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.MIN_VALUE, Double.MAX_VALUE};
        Random g = Paths.rng("own instant", 0);
        for (int i = 0; i < 20_000; i++) {
            double[] s = new double[6];
            for (int j = 0; j < 6; j++) {
                s[j] = g.nextInt(3) == 0 ? odd[g.nextInt(odd.length)] : 1e7 * g.nextGaussian();
            }
            long t = switch (g.nextInt(4)) {
                case 0 -> Long.MIN_VALUE;
                case 1 -> Long.MAX_VALUE;
                case 2 -> 0;
                default -> g.nextLong();
            };
            AstroState a = anchor(t, s);
            double mu = mus[g.nextInt(mus.length)];
            var got = assertInstanceOf(CoastResult.Success.class, Coast.of(a, mu).at(t));
            assertEquals(Paths.bits(new CoastResult.Success(a, got.accuracyGuaranteed())), Paths.bits(got));
            boolean valid = mu > 0 && !Double.isInfinite(mu) && (s[0] != 0 || s[1] != 0 || s[2] != 0);
            int supported = valid ? new Orbit(s, mu).supported(1e-9) : -1;
            if (supported != 0) {
                assertEquals(supported == 1, got.accuracyGuaranteed(), "R3 at the anchor of " + a + " mu " + mu);
            }
        }
    }

    @Test
    void invalidInputComesFirst() {
        double[][] states = {{0, 0, 0, 1, 2, 3}, {-0.0, 0, -0.0, 0, 0, 0}};
        long[] times = {1, -1, Paths.YEAR, Paths.LIMIT, Long.MAX_VALUE, Long.MIN_VALUE};
        for (long t : times) {
            for (double[] s : states) {
                fails(FailureReason.INVALID_INPUT, Coast.of(anchor(0, s), EARTH).at(t), "state " + List.of(s[0], s[3]));
            }
            for (double mu : new double[] {0, -0.0, -1, -EARTH, Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY}) {
                fails(FailureReason.INVALID_INPUT, Coast.of(anchor(0, LOW), mu).at(t), "mu " + mu);
                // Radial as well: INVALID_INPUT is the first reason.
                fails(FailureReason.INVALID_INPUT, Coast.of(anchor(0, 7e6, 0, 0, -100, 0, 0), mu).at(t), "mu " + mu);
            }
        }
    }

    /** Radial means that r x v is exactly zero for the doubles, also where the products underflow. */
    @Test
    void radialIsDecidedExactly() {
        double[][] radial = {{7e6, 0, 0, 0, 0, 0}, {7e6, 0, 0, 1500, 0, 0}, {7e6, 0, 0, -1500, 0, 0},
            {1e6, 2e6, -3e6, 1, 2, -3}, {1e6, 2e6, -3e6, -0.5, -1, 1.5}, {3e6, -0.0, 0, -0.0, 0, -0.0}};
        for (double[] s : radial) {
            for (long t : new long[] {1, -1, 1_000_000, -Paths.YEAR, Paths.LIMIT, Long.MAX_VALUE, Long.MIN_VALUE}) {
                fails(FailureReason.UNSUPPORTED_RADIAL, Coast.of(anchor(0, s), EARTH).at(t), "radial " + t);
            }
        }
        // Not radial, though a cross product in doubles is 0 or underflows.
        double[][] nearly = {{7e6, 0, 0, 1500, Double.MIN_VALUE, 0}, {7e6, 1e-300, 0, 1500, 0, 0},
            {1.1 * 3e6, 1.3 * 3e6, 0, 1.1 * 700, 1.3 * 700, 0}, {7e6, 0, 0, 0, 0, 1e-320}};
        int tested = 0;
        for (double[] s : nearly) {
            if (new Orbit(s, EARTH).radial) {
                continue;
            }
            tested++;
            CoastResult soon = Coast.of(anchor(0, s), EARTH).at(1_000_000);
            assertInstanceOf(CoastResult.Success.class, soon, "one second into a near-radial fall");
            fails(FailureReason.UNSUPPORTED_MIN_DISTANCE, Coast.of(anchor(0, s), EARTH).at(Paths.YEAR), "a year later");
        }
        assertTrue(tested >= 3, "suite defect: " + tested);
    }

    /**
     * The first instant with UNSUPPORTED_MIN_DISTANCE, found by bisection, is within 1 ms of the
     * exact one; every instant sampled before it succeeds and every one after it fails.
     */
    @Test
    void theNearRadialInstant() {
        var bad = new Checks.Failures();
        double[] worst = {0};
        int n = Paths.count(12_000);
        long found = IntStream.range(0, n).parallel().filter(i -> {
            Random g = Paths.rng("near-radial instant", i);
            int group = i % 4;
            double mu = group < 3 ? Paths.mu(group) : Paths.log(g, 1e-2, 2e20);
            double r = Paths.log(g, Math.max(10, Math.cbrt(1e4 * mu)) * 1.0001, 1.49e13);
            double f = switch (g.nextInt(4)) {
                case 0 -> Paths.log(g, 1e-5, 0.1);
                case 1 -> (g.nextBoolean() ? 1 : -1) * Paths.log(g, 1e-14, 1e-5);
                case 2 -> 0;
                default -> -Paths.log(g, 1e-6, 8.9);
            };
            double ratio = 1e6 * (g.nextBoolean() ? 1 + Paths.log(g, 1e-9, 1) : Paths.log(g, 1.01, 1e12));
            double[] s = Paths.state(g, mu, r, r / ratio, f, g.nextInt(4) == 0 ? 1 : -1);
            Orbit o = s == null ? null : new Orbit(s, mu);
            // Passes that only graze the threshold are decided by its own rounding.
            if (o == null || o.supported(1e-9) != 1 || o.q.div(o.r0).value() > 1e-6 * (1 - 1e-9)) {
                return false;
            }
            int sign = o.tooClose(1) == null || g.nextInt(4) == 0 && o.tooClose(-1) != null ? -1 : 1;
            Big exact = o.tooClose(sign);
            if (exact == null) {
                return false;
            }
            BigInteger due = exact.mul(1_000_000).abs().rint();
            if (due.bitLength() > 62 || due.longValueExact() > Paths.LIMIT - 1_000_000_000) {
                return false;
            }
            long at = due.longValueExact();
            long from = sign * (long) (g.nextDouble() * -4e18);
            Coast coast = Paths.coast(o, from);
            String where = Paths.describe(o) + " from " + from;
            long lo = 0;
            long hi = at + 1_000_000_000;
            if (!failed(coast, from + sign * hi)) {
                bad.add("no failure 1000 s after it is due, at " + sign * at + " us: " + where);
                return true;
            }
            while (hi - lo > 1) {
                long mid = lo + (hi - lo) / 2;
                if (failed(coast, from + sign * mid)) {
                    hi = mid;
                } else {
                    lo = mid;
                }
            }
            double off = Big.of(BigInteger.valueOf(sign * hi)).sub(exact.mul(1_000_000)).abs().value();
            synchronized (worst) {
                worst[0] = Math.max(worst[0], off);
            }
            if (off > 1001) {
                bad.add("fails from " + sign * hi + " us, " + off + " us from the exact instant: " + where);
            }
            for (int k = 0; k < 12; k++) {
                long before = Math.min(hi - 1, (long) (g.nextDouble() * hi));
                long after = hi + Math.min(Paths.LIMIT - hi, (long) Paths.log(g, 1, Paths.LIMIT));
                if (k == 0) {
                    before = hi - 1;
                    after = Paths.LIMIT;
                }
                if (failed(coast, from + sign * before)) {
                    bad.add("fails at " + sign * before + " us but not at " + (sign * hi - sign) + ": " + where);
                }
                if (!failed(coast, from + sign * after)) {
                    bad.add("succeeds at " + sign * after + " us, after failing at " + sign * hi + ": " + where);
                }
            }
            return true;
        }).count();
        Checks.report("near-radial.txt", found + " coasts; the first failure is at most " + worst[0]
            + " us from the exact instant (limit 1000, plus 1 for whole microseconds)");
        bad.check("R1, UNSUPPORTED_MIN_DISTANCE");
        assertTrue(found > n / 8, "suite defect: only " + found + " near-radial coasts");
    }

    private static boolean failed(Coast c, long t) {
        CoastResult r = c.at(t);
        if (r instanceof CoastResult.Failure f) {
            assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, f.reason());
            return true;
        }
        return false;
    }

    /**
     * The elapsed time is exact for every pair of longs. Beyond the clock limit R2 sets no figures,
     * so there the state must only be the right one to a relative 1e-6: a sum that wraps around is
     * a different instant altogether.
     */
    @Test
    void extremeInstants() {
        long[] ends = {Long.MIN_VALUE, Long.MIN_VALUE + 1, -Paths.LIMIT, -1, 0, 1, Paths.LIMIT, Long.MAX_VALUE - 1,
            Long.MAX_VALUE};
        double sun = Paths.mu(0);
        double[][] states = {LOW, {-3e6, 4e6, 1.2e7, 2000.5, -1500.25, 750.125}, {7e6, 0, 0, 0, 11_931, 0},
            {1.5e11, 0, 0, 0, 29_780, 0}, {5e11, 1e11, 0, -20_000, 5_000, 3}};
        var bad = new Checks.Failures();
        for (int i = 0; i < states.length; i++) {
            Orbit o = new Orbit(states[i], i < 3 ? EARTH : sun);
            for (long from : ends) {
                Coast coast = Paths.coast(o, from);
                for (long t : ends) {
                    BigInteger elapsed = BigInteger.valueOf(t).subtract(BigInteger.valueOf(from));
                    if (elapsed.abs().bitLength() <= 62) {
                        Checks.supported(o, from, t, coast.at(t), bad);
                        continue;
                    }
                    var got = assertInstanceOf(CoastResult.Success.class, coast.at(t), from + " to " + t);
                    Orbit.State exact = o.at(elapsed);
                    double off = Orbit.error(exact.r(), Paths.six(got.state().state()), 0);
                    if (!(off <= 1e-6 * exact.distance().value())) {
                        bad.add("from " + from + " to " + t + ": " + off + " m from the exact motion: " + Paths.describe(o));
                    }
                }
            }
        }
        // One microsecond is one microsecond, wherever the clock stands.
        for (long from : new long[] {Long.MIN_VALUE, -Paths.LIMIT - 1, 1L << 53, Paths.LIMIT, Long.MAX_VALUE - 1}) {
            CoastResult.Success here = (CoastResult.Success) Coast.of(anchor(from, LOW), EARTH).at(from + 1);
            CoastResult.Success zero = (CoastResult.Success) Coast.of(anchor(0, LOW), EARTH).at(1);
            assertEquals(zero.state().state(), here.state().state(), "from " + from);
        }
        bad.check("R1, exact elapsed time");
    }

    /** The result depends on the elapsed time only through the anchor's instant and t. */
    @ParameterizedTest
    @ValueSource(longs = {1, 1L << 53, (1L << 53) + 1, 3_000_000_000_000_000_001L})
    void anchorsInstantDoesNotMatter(long from) {
        Random g = Paths.rng("shifted anchors", from);
        for (int i = 0; i < 3000; i++) {
            Orbit o = Paths.draw(g, i % 4, Paths.Family.values()[i % 7]);
            if (o == null) {
                continue;
            }
            long t = Math.abs(Paths.elapsed(g, o));
            CoastResult a = Paths.coast(o, 0).at(t);
            CoastResult b = Paths.coast(o, from).at(from + t);
            if (a instanceof CoastResult.Success x && b instanceof CoastResult.Success y) {
                assertEquals(x.state().state(), y.state().state(), Paths.describe(o) + " +" + t);
                assertEquals(x.accuracyGuaranteed(), y.accuracyGuaranteed());
            } else {
                assertEquals(Paths.bits(a), Paths.bits(b), Paths.describe(o) + " +" + t);
            }
        }
    }

    /** R3: just inside every bound of the supported coast the flag is true, just outside it is false. */
    @Test
    void theFlagAtEachBound() {
        var bad = new Checks.Failures();
        int[] tried = new int[12];
        Random g = Paths.rng("flag", 0);
        for (int i = 0; i < Paths.count(24_000); i++) {
            int which = i % 6;
            boolean inside = i / 6 % 2 == 0;
            double nudge = (inside ? -1 : 1) * (g.nextInt(3) == 0 ? Paths.log(g, 3e-9, 0.5) : Paths.log(g, 3e-9, 1e-7));
            double r = Paths.log(g, 12, 1.4e13);
            double mu = Paths.log(g, 1.1e-2, 1.9e20);
            double f = switch (g.nextInt(3)) {
                case 0 -> 1 - 0.99 * g.nextDouble();
                case 1 -> Paths.log(g, 1e-6, 1);
                default -> -8.5 * g.nextDouble();
            };
            switch (which) {
                case 0 -> mu = 1e-2 * (1 - nudge);
                case 1 -> mu = 2e20 * (1 + nudge);
                case 2 -> r = 10 * (1 - nudge);
                case 3 -> r = 1.5e13 * (1 + nudge);
                case 4 -> f = 1 - 10 * (1 + nudge);
                default -> r = Math.cbrt(1e4 * mu) * (1 - nudge);
            }
            double top = f > 0 ? Math.min((2 - f) / f, 1e4) : 1e4;
            double[] s = Paths.state(g, mu, r, r / (1 + (top - 1) * g.nextDouble() * 0.999), f, g.nextBoolean() ? 1 : -1);
            if (s == null) {
                continue;
            }
            Orbit o = new Orbit(s, mu);
            int supported = o.supported(1e-9);
            if (supported != (inside ? 1 : -1)) {
                continue;               // outside another bound, or rounded into the margin
            }
            tried[which * 2 + (inside ? 0 : 1)]++;
            Coast coast = Paths.coast(o, 0);
            for (long t : new long[] {0, 1, -1, 3_600_000_000L, Paths.HOP + 1, -Paths.YEAR, Paths.LIMIT, -Paths.LIMIT,
                Long.MAX_VALUE}) {
                CoastResult got = coast.at(t);
                if (got instanceof CoastResult.Success ok) {
                    if (ok.accuracyGuaranteed() != inside) {
                        bad.add("flag " + ok.accuracyGuaranteed() + " at " + t + " us, bound " + which + ", nudge " + nudge
                            + ": " + Paths.describe(o));
                    }
                } else if (inside && !(((CoastResult.Failure) got).reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE
                        && o.q.div(o.r0).value() < 1e-6)) {
                    bad.add("a supported coast failed at " + t + ": " + got + ": " + Paths.describe(o));
                }
            }
        }
        bad.check("R3, accuracyGuaranteed");
        for (int k = 0; k < tried.length; k++) {
            assertTrue(tried[k] > Paths.count(50), "suite defect: bound " + k / 2 + (k % 2 == 0 ? " inside " : " outside ") + tried[k]);
        }
    }

    /** Inputs far outside the supported coast: a value, never an exception, never a guarantee. */
    @Test
    void nothingThrows() {
        double[] odd = {0, -0.0, Double.MIN_VALUE, -Double.MAX_VALUE, 1};
        IntStream.range(0, Paths.count(200_000)).parallel().forEach(i -> {
            Random g = Paths.rng("anything", i);
            double[] s = new double[6];
            int extent = 1 + g.nextInt(300);
            for (int j = 0; j < 6; j++) {
                s[j] = g.nextInt(40) == 0 ? odd[g.nextInt(odd.length)]
                    : g.nextGaussian() * Math.pow(10, extent * (2 * g.nextDouble() - 1));
            }
            double mu = g.nextInt(40) == 0 ? odd[g.nextInt(odd.length)] : Math.pow(10, extent * (2 * g.nextDouble() - 1));
            long from = g.nextInt(4) == 0 ? g.nextLong() : 0;
            long t = g.nextInt(3) == 0 ? g.nextLong() : (long) Math.pow(10, 18 * g.nextDouble());
            String where = "mu=" + mu + " s=" + java.util.Arrays.toString(s) + " " + from + " to " + t;
            CoastResult got = assertDoesNotThrow(() -> Coast.of(anchor(from, s), mu).at(t), where);
            if (got instanceof CoastResult.Success ok) {
                for (double x : Paths.six(ok.state().state())) {
                    assertTrue(t == from || Double.isFinite(x), "not finite: " + where);
                }
            }
        });
    }

    /** R1: any order, any number of times, from any number of threads. */
    @Test
    void sameBitsInAnyOrderAndFromThreads() {
        record Query(int coast, long t) {}
        Random g = Paths.rng("order", 0);
        List<Orbit> orbits = new ArrayList<>();
        while (orbits.size() < 60) {
            Orbit o = Paths.draw(g, orbits.size() % 4, Paths.Family.values()[orbits.size() % 7]);
            if (o != null) {
                orbits.add(o);
            }
        }
        List<Query> queries = new ArrayList<>();
        for (int i = 0; i < 12_000; i++) {
            int k = g.nextInt(orbits.size());
            queries.add(new Query(k, Paths.elapsed(g, orbits.get(k))));
        }
        List<List<Object>> fresh = queries.stream()
            .map(q -> Paths.bits(Paths.coast(orbits.get(q.coast), 0).at(q.t))).toList();
        List<Coast> shared = orbits.stream().map(o -> Paths.coast(o, 0)).toList();
        for (int round = 0; round < 3; round++) {
            List<Integer> order = new ArrayList<>(IntStream.range(0, queries.size()).boxed().toList());
            Collections.shuffle(order, g);
            for (int i : order) {
                assertEquals(fresh.get(i), Paths.bits(shared.get(queries.get(i).coast).at(queries.get(i).t)));
            }
            List<List<Object>> parallel = order.parallelStream()
                .map(i -> Paths.bits(shared.get(queries.get(i).coast).at(queries.get(i).t))).toList();
            for (int j = 0; j < order.size(); j++) {
                assertEquals(fresh.get(order.get(j)), parallel.get(j));
            }
        }
    }
}
