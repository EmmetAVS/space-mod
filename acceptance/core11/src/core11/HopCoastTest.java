package core11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;
import spacemod.orbit.FailureReason;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;

/** R5.1 and R5.5, the latter as CORE-13 replaces it. */
class HopCoastTest {
    private static final String EARTH = "spacemod:earth";

    /** R5.1 written out: the anchor R5.1 ends on, or the failure, and the flag so far. */
    private record Walk(AstroState anchor, boolean accurate, FailureReason failure) {}

    private static Walk walk(AstroState anchor, double mu, long t) {
        AstroState a = anchor;
        boolean accurate = true;
        while (Math.subtractExact(t, a.t()) > C.HOP) {
            PropagationResult r = ExactPropagation.propagate(a.state(), mu, C.HOP);
            if (r instanceof PropagationResult.Failure f) {
                return new Walk(a, false, f.reason());
            }
            var s = (PropagationResult.Success) r;
            accurate &= s.diagnostics().accuracyGuaranteed();
            a = new AstroState(a.body(), a.t() + C.HOP, s.state());
        }
        return new Walk(a, accurate, null);
    }

    private static void check(AstroState anchor, double mu, long t, C.Failures bad) {
        String what = "anchor=" + anchor + " mu=" + mu + " t=" + t;
        Walk w = walk(anchor, mu, t);
        CoastResult re = HopCoast.reanchor(anchor, mu, t);
        CoastResult at = HopCoast.stateAt(anchor, mu, t);
        if (w.failure() != null) {
            for (CoastResult r : new CoastResult[] {re, at}) {
                if (!(r instanceof CoastResult.Failure f && f.reason() == w.failure())) {
                    bad.add(what + ": expected Failure " + w.failure() + " got " + r);
                }
            }
            return;
        }
        same(re, w.anchor(), w.accurate(), "reanchor " + what, bad);
        if (t == w.anchor().t()) {
            same(at, w.anchor(), w.accurate(), "stateAt " + what, bad);
            return;
        }
        PropagationResult last = ExactPropagation.propagate(w.anchor().state(), mu, t - w.anchor().t());
        if (last instanceof PropagationResult.Success s) {
            same(at, new AstroState(anchor.body(), t, s.state()),
                w.accurate() && s.diagnostics().accuracyGuaranteed(), "stateAt " + what, bad);
        } else {
            FailureReason reason = ((PropagationResult.Failure) last).reason();
            if (!(at instanceof CoastResult.Failure f && f.reason() == reason)) {
                bad.add("stateAt " + what + ": expected Failure " + reason + " got " + at);
            }
        }
    }

    private static void same(CoastResult got, AstroState expected, boolean accurate, String what, C.Failures bad) {
        if (!(got instanceof CoastResult.Success s)) {
            bad.add(what + ": expected success got " + got);
            return;
        }
        // Record equality compares doubles by their bits.
        if (!s.state().equals(expected) || s.accuracyGuaranteed() != accurate) {
            bad.add(what + ": expected " + expected + " accurate=" + accurate + " got " + s);
        }
    }

    private static List<AstroState> anchors(Random g) {
        List<AstroState> out = new ArrayList<>();
        List<Coasts.Coast> cases = new ArrayList<>(Coasts.low());
        cases.addAll(Coasts.eccentric());
        cases.addAll(Coasts.farReturns());
        cases.addAll(Coasts.hopArrivals());
        cases.addAll(Coasts.hyperbolic());
        long[] times = {0, 1, -77, 2_505_600_000_001L, 1L << 60, -(1L << 61)};
        int i = 0;
        for (Coasts.Coast c : cases) {
            out.add(new AstroState(c.body().id(), times[i++ % times.length], C.state(C.pos(c.state()), C.vel(c.state()))));
        }
        return out;
    }

    private static double mu(AstroState a) {
        return a.body().equals(EARTH) ? C.EARTH : a.body().endsWith("moon") ? C.MOON : C.SUN;
    }

    @Test
    void theLoopOfR51() {
        Random g = C.rng("r51");
        C.Failures bad = new C.Failures();
        for (AstroState a : anchors(g)) {
            double mu = mu(a);
            List<Long> times = new ArrayList<>(List.of(a.t(), a.t() + 1, a.t() - 1, a.t() + C.HOP - 1, a.t() + C.HOP,
                a.t() + C.HOP + 1, a.t() + 2 * C.HOP, a.t() + 2 * C.HOP + 1, a.t() + 5 * C.HOP - 7,
                a.t() + 40 * C.HOP, a.t() - 3 * C.HOP - 11, a.t() + C.S));
            for (int i = 0; i < 10; i++) {
                times.add(a.t() + (long) (g.nextDouble() * 6 * C.HOP));
            }
            for (long t : times) {
                check(a, mu, t, bad);
            }
        }
        bad.check("R5.1");
    }

    @Test
    void manyHops() {
        C.Failures bad = new C.Failures();
        var a = new AstroState(EARTH, 5, C.state(C.a(7e6, 0, 0), C.a(0, 7546.053290107542, 1)));
        for (long t : new long[] {5 + 3000 * C.HOP, 5 + 3000 * C.HOP + 1, 5 + 1001 * C.HOP - 1}) {
            check(a, C.EARTH, t, bad);
        }
        bad.check("R5.1 over many hops");
    }

    @Test
    void failures() {
        C.Failures bad = new C.Failures();
        StateVector rest = C.state(C.a(7e6, 0, 0), C.a(0, 0, 0));
        var radial = new AstroState(EARTH, 100, rest);
        for (long t : new long[] {100, 101, 100 + C.HOP, 101 + C.HOP, 100 + 7 * C.HOP, 99}) {
            check(radial, C.EARTH, t, bad);
        }
        // At the anchor's own instant no propagation is needed.
        var at = (CoastResult.Success) HopCoast.stateAt(radial, C.EARTH, 100);
        assertTrue(at.accuracyGuaranteed() && at.state().equals(radial));
        assertEquals(new CoastResult.Success(radial, true), HopCoast.reanchor(radial, C.EARTH, 100));
        // reanchor does not perform the last propagation, so it succeeds where stateAt fails.
        assertTrue(HopCoast.reanchor(radial, C.EARTH, 100 + C.HOP) instanceof CoastResult.Success);
        assertTrue(HopCoast.stateAt(radial, C.EARTH, 100 + C.HOP) instanceof CoastResult.Failure);
        // Invalid mu.
        var fine = new AstroState(EARTH, 0, C.state(C.a(7e6, 0, 0), C.a(0, 7546, 0)));
        for (double mu : new double[] {-1, 0, Double.NaN}) {
            check(fine, mu, 3 * C.HOP, bad);
            check(fine, mu, 1, bad);
        }
        // A passage below the minimum distance in the third hop.
        Random g = C.rng("deep");
        double[] peri = C.periapsisState(g, C.EARTH, 100, 1 - 1e-7);
        double[] start = C.move(peri, C.EARTH, -(2.5 * C.HOP / 1e6));
        var diving = new AstroState(EARTH, 0, C.state(C.pos(start), C.vel(start)));
        for (long t : new long[] {C.HOP, 2 * C.HOP, 2 * C.HOP + 1, 3 * C.HOP, 3 * C.HOP + 1, 9 * C.HOP}) {
            check(diving, C.EARTH, t, bad);
        }
        bad.check("R5.1 failures");
    }

    @Test
    void theFlagNeedsEveryHop() {
        C.Failures bad = new C.Failures();
        // Starts beyond CORE-01's distance range and falls inside it during the first hop.
        var outside = new AstroState("spacemod:sun", 0, C.state(C.a(1.6e13, 0, 0), C.a(-1e6, 10, 0)));
        assertTrue(ExactPropagation.propagate(outside.state(), C.SUN, C.HOP)
            instanceof PropagationResult.Success s && !s.diagnostics().accuracyGuaranteed());
        for (long t : new long[] {1, C.HOP, C.HOP + 1, 2 * C.HOP, 3 * C.HOP}) {
            check(outside, C.SUN, t, bad);
            if (HopCoast.stateAt(outside, C.SUN, t) instanceof CoastResult.Success s) {
                assertTrue(!s.accuracyGuaranteed(), "a later hop inside the range must not restore the flag, t=" + t);
            }
        }
        // Eccentricity far above 10: never guaranteed.
        var fast = new AstroState(EARTH, 0, C.state(C.a(7e6, 0, 0), C.a(0, 40_000, 0)));
        check(fast, C.EARTH, 3 * C.HOP, bad);
        assertTrue(!((CoastResult.Success) HopCoast.stateAt(fast, C.EARTH, 3 * C.HOP)).accuracyGuaranteed());
        assertTrue(((CoastResult.Success) HopCoast.stateAt(fast, C.EARTH, 0)).accuracyGuaranteed());
        bad.check("R5.1 accuracyGuaranteed");
    }

    @Test
    void overflowThrows() {
        var state = C.state(C.a(7e6, 0, 0), C.a(0, 7546, 0));
        long[][] pairs = {{-1, Long.MAX_VALUE}, {Long.MIN_VALUE, 0}, {Long.MIN_VALUE, Long.MAX_VALUE},
            {Long.MAX_VALUE, -10}, {2, Long.MIN_VALUE}};
        for (long[] p : pairs) {
            var a = new AstroState(EARTH, p[0], state);
            assertThrows(ArithmeticException.class, () -> HopCoast.stateAt(a, C.EARTH, p[1]));
            assertThrows(ArithmeticException.class, () -> HopCoast.reanchor(a, C.EARTH, p[1]));
        }
        // Not overflowing at the ends of the range.
        var last = new AstroState(EARTH, Long.MAX_VALUE - 3 * C.HOP, state);
        C.Failures bad = new C.Failures();
        check(last, C.EARTH, Long.MAX_VALUE, bad);
        check(new AstroState(EARTH, Long.MIN_VALUE, state), C.EARTH, Long.MIN_VALUE + 2 * C.HOP + 3, bad);
        bad.check("R5.1 ends of the range");
    }

    /** R5.5: whole hops equal the earlier propagator and hop rule, on the ellipses of CORE-13 R3. */
    @Test
    void wholeHopsAreUnchanged() {
        Random g = C.rng("r55");
        C.Failures bad = new C.Failures();
        int checked = 0;
        var earlier = new core11.earlier.KeplerPropagator();
        for (AstroState a : anchors(g)) {
            double mu = mu(a);
            double[] s = C.six(a.state());
            var old = new core11.earlier.StateVector(new core11.earlier.Vector3(s[0], s[1], s[2]),
                new core11.earlier.Vector3(s[3], s[4], s[5]));
            for (int k = 1; k <= 8; k++) {
                if (!(earlier.propagate(old, mu, 2_592_000.0)
                        instanceof core11.earlier.PropagationResult.Success ok)) {
                    break;
                }
                var p = ok.state().position();
                var from = old.position();
                var speed = old.velocity();
                if (!C.keptByCore13(C.a(from.x(), from.y(), from.z()), C.a(speed.x(), speed.y(), speed.z()),
                        C.a(p.x(), p.y(), p.z()), mu)) {
                    break;
                }
                old = ok.state();
                checked++;
                String expected = old.toString();
                for (CoastResult r : new CoastResult[] {HopCoast.stateAt(a, mu, a.t() + k * C.HOP),
                        HopCoast.reanchor(a, mu, a.t() + k * C.HOP + 1)}) {
                    if (!(r instanceof CoastResult.Success got) || got.state().t() != a.t() + k * C.HOP
                            || !got.state().state().toString().equals(expected)) {
                        bad.add("anchor=" + a + " hops=" + k + " expected " + expected + " got " + r);
                    }
                }
            }
        }
        assertTrue(checked > 200, "suite defect: " + checked);
        bad.check("R5.5");
    }

    @Test
    void deterministicAndThreadSafe() throws Exception {
        List<AstroState> anchors = anchors(C.rng("threads")).subList(0, 40);
        List<CoastResult> first = anchors.stream()
            .map(a -> HopCoast.stateAt(a, mu(a), a.t() + 3 * C.HOP + 12_345)).toList();
        try (var pool = Executors.newFixedThreadPool(8)) {
            var work = new ArrayList<java.util.concurrent.Future<?>>();
            for (int n = 0; n < 32; n++) {
                work.add(pool.submit(() -> {
                    for (int i = 0; i < anchors.size(); i++) {
                        AstroState a = anchors.get(i);
                        assertEquals(first.get(i), HopCoast.stateAt(a, mu(a), a.t() + 3 * C.HOP + 12_345));
                    }
                }));
            }
            for (var w : work) {
                w.get();
            }
        }
    }
}
