package task001;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.FailureReason;
import spacemod.orbit.Invariants;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;

/**
 * Shared assertions for the behavioural contract (docs/tasks/001-orbital-simulator.md at
 * contract revision b8754eddff35c9e1721250a4cdd5c6d5419f2cbf, "Behavioral contract").
 */
public final class Checks {
    private Checks() {}

    public static PropagationResult.Success success(PropagationResult r, String context) {
        assertNotNull(r, context + ": null result");
        if (r instanceof PropagationResult.Success s) {
            assertNotNull(s.state(), context + ": success without state");
            assertTrue(Accuracy.finite(s.state()), context + ": non-finite state in a success: " + s.state());
            return s;
        }
        return fail(context + ": expected success, got " + Accuracy.describe(r));
    }

    /**
     * An explicit failure with the given reason, a non-blank message and the failure
     * diagnostics the contract prescribes ("Diagnostics on Failure").
     */
    public static PropagationResult.Failure failure(PropagationResult r, FailureReason reason, String context) {
        assertNotNull(r, context + ": null result");
        if (r instanceof PropagationResult.Failure f) {
            assertEquals(reason, f.reason(), context + ": wrong failure reason (" + f.message() + ")");
            assertNotNull(f.message(), context + ": failure without message");
            assertFalse(f.message().isBlank(), context + ": failure with blank message");
            failureDiagnostics(f, context);
            return f;
        }
        return fail(context + ": expected failure " + reason + ", got " + Accuracy.describe(r));
    }

    /** Contract, "Diagnostics on Failure". */
    public static void failureDiagnostics(PropagationResult.Failure f, String context) {
        String c = context + " [failure diagnostics]";
        Diagnostics d = f.diagnostics();
        assertNotNull(d, c + ": missing");
        assertNotNull(d.algorithm(), c + ": no algorithm");
        assertFalse(d.algorithm().isBlank(), c + ": blank algorithm");
        assertNotNull(d.settings(), c + ": no settings");
        assertNull(d.finalInvariants(), c + ": finalInvariants must be null");
        assertTrue(Double.isNaN(d.energyDrift()), c + ": energyDrift must be NaN, was " + d.energyDrift());
        assertTrue(Double.isNaN(d.angularMomentumDrift()), c + ": angularMomentumDrift must be NaN, was " + d.angularMomentumDrift());
        assertTrue(Double.isNaN(d.minimumDistanceInSpan()), c + ": minimumDistanceInSpan must be NaN, was " + d.minimumDistanceInSpan());
        if (f.reason() == FailureReason.INVALID_INPUT) {
            assertNull(d.conic(), c + ": conic must be null for INVALID_INPUT");
            assertNull(d.initial(), c + ": initial must be null for INVALID_INPUT");
        }
        assertFalse(accuracyGuaranteed(d), c + ": accuracyGuaranteed must be false on a failure");
    }

    /** elapsedTime equals the requested duration bit for bit, including the sign of -0.0. */
    public static void elapsed(PropagationResult.Success s, double dt, String context) {
        assertEquals(Double.doubleToRawLongBits(dt), Double.doubleToRawLongBits(s.elapsedTime()),
                context + ": elapsed time " + s.elapsedTime() + " is not bit-identical to the requested " + dt);
    }

    // ------------------------------------------------------------------ accuracyGuaranteed

    private static final Method ACCURACY_GUARANTEED = find();

    private static Method find() {
        try {
            return Diagnostics.class.getMethod("accuracyGuaranteed");
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Diagnostics.accuracyGuaranteed() (contract P6). Read reflectively because the record
     * signature printed in the contract omits the component although the text requires it
     * (suite.md, ambiguity A1); a missing accessor fails the calling test.
     */
    public static boolean accuracyGuaranteed(Diagnostics d) {
        if (ACCURACY_GUARANTEED == null) {
            return fail("Diagnostics has no accuracyGuaranteed() accessor (contract P6)");
        }
        try {
            Object v = ACCURACY_GUARANTEED.invoke(d);
            if (v instanceof Boolean b) {
                return b;
            }
            return fail("Diagnostics.accuracyGuaranteed() is not boolean: " + v);
        } catch (ReflectiveOperationException e) {
            return fail("cannot read accuracyGuaranteed: " + e);
        }
    }

    /**
     * Inputs clearly inside the supported operating range, with a margin, so that the
     * contract's permission to decide accuracyGuaranteed conservatively "near the edges"
     * cannot apply (suite.md, ambiguity A2): mu in [1e-1, 2e19], |r0| in [100 m, 1.5e12 m],
     * e <= 9, |dt| <= 27 days.
     */
    public static boolean clearlyInside(double[] r0, double mu, double e, double dt) {
        double r = Accuracy.norm(r0).doubleValue();
        return mu >= 1e-1 && mu <= 2e19 && r >= 100 && r <= 1.5e12 && e <= 9 && Math.abs(dt) <= 27 * 86400.0;
    }

    /** Inside the supported range for mu, |r0| and |dt| (contract bounds, inclusive; e is checked separately). */
    public static boolean inRange(double r0, double mu, double dt) {
        return mu >= 1e-2 && mu <= 2e20 && r0 >= 10 && r0 <= 1.5e13 && Math.abs(dt) <= 30 * 86400.0;
    }

    /** Outside the supported operating range by a clear margin (accuracyGuaranteed must be false). */
    public static boolean clearlyOutside(double[] r0, double mu, double e, double dt) {
        double r = Accuracy.norm(r0).doubleValue();
        return mu < 0.5e-2 || mu > 4e20 || r < 5 || r > 3e13 || e > 11 || Math.abs(dt) > 31 * 86400.0;
    }

    // ------------------------------------------------------------------ success diagnostics

    /**
     * Contract, "Diagnostics on Success": constant algorithm name, the settings used,
     * non-negative work counters, non-null conic, invariants of the input and the returned
     * state, drifts as defined using the returned state, minimumDistanceInSpan >= f |r0|.
     *
     * @param settings the settings the engine was constructed with
     */
    public static void diagnostics(PropagationResult.Success s, StateVector in, double mu, SolverSettings settings, String context) {
        Diagnostics d = s.diagnostics();
        assertNotNull(d, context + ": no diagnostics");
        assertNotNull(d.algorithm(), context + ": no algorithm name");
        assertFalse(d.algorithm().isBlank(), context + ": blank algorithm name");
        assertEquals(settings, d.settings(), context + ": diagnostics.settings is not the settings used");
        assertTrue(d.iterations() >= 0 && d.bisections() >= 0 && d.revolutionsSkipped() >= 0, context + ": negative work counters");
        assertNotNull(d.conic(), context + ": conic is null");
        double[] r0 = Accuracy.arr(in.position());
        double[] v0 = Accuracy.arr(in.velocity());
        double[] rf = Accuracy.arr(s.state().position());
        double[] vf = Accuracy.arr(s.state().velocity());
        invariant(d.initial(), r0, v0, mu, context + " [initial invariants]");
        invariant(d.finalInvariants(), rf, vf, mu, context + " [final invariants]");

        // drifts as defined, from the returned state
        BigDecimal r0n = Accuracy.norm(r0);
        BigDecimal rfn = Accuracy.norm(rf);
        BigDecimal minR = r0n.min(rfn);
        BigDecimal de = Accuracy.energy(rf, vf, mu).subtract(Accuracy.energy(r0, v0, mu)).abs();
        double eExact = de.multiply(minR).divide(Accuracy.bd(mu), Accuracy.MC).doubleValue();
        double v0n = Accuracy.norm(v0).doubleValue();
        double vfn = Accuracy.norm(vf).doubleValue();
        double eScale = (v0n * v0n + vfn * vfn) * minR.doubleValue() / mu + 2;
        double eTol = 64 * Accuracy.U * eScale + 0.01 * eExact;
        assertTrue(Math.abs(d.energyDrift() - eExact) <= eTol, context + String.format(
                ": reported energyDrift %.6e differs from |E_f-E_0|/(mu/min(|r0|,|r_f|)) = %.6e by more than %.3e",
                d.energyDrift(), eExact, eTol));
        double h0 = Accuracy.norm(Accuracy.h(r0, v0));
        BigDecimal[] h0v = Accuracy.h(r0, v0);
        BigDecimal[] hfv = Accuracy.h(rf, vf);
        BigDecimal[] dh = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            dh[i] = hfv[i].subtract(h0v[i]);
        }
        double hExact = Accuracy.norm(dh) / h0;
        double hTol = 64 * Accuracy.U * (r0n.doubleValue() * v0n + rfn.doubleValue() * vfn) / h0 + 0.01 * hExact;
        assertTrue(Math.abs(d.angularMomentumDrift() - hExact) <= hTol, context + String.format(
                ": reported angularMomentumDrift %.6e differs from |h_f-h_0|/|h_0| = %.6e by more than %.3e",
                d.angularMomentumDrift(), hExact, hTol));
        minimumDistance(d, r0, settings.minimumDistanceFraction(), context);
    }

    /** minimumDistanceInSpan >= f |r0| (up to the rounding of the reported double, 4 ulp). */
    static void minimumDistance(Diagnostics d, double[] r0, double fraction, String context) {
        double md = d.minimumDistanceInSpan();
        assertTrue(atLeastFractionOfR0(md, r0, fraction),
                context + ": minimumDistanceInSpan " + md + " < f |r0| = " + Accuracy.bd(fraction).multiply(Accuracy.norm(r0)).doubleValue());
    }

    /**
     * The contract's "minimumDistanceInSpan >= f |r0|". +Infinity satisfies it (an exact minimum
     * above the largest double rounds to +Infinity); NaN and -Infinity do not (v2, CR-V1).
     */
    static boolean atLeastFractionOfR0(double md, double[] r0, double fraction) {
        if (md == Double.POSITIVE_INFINITY) {
            return true;
        }
        BigDecimal limit = Accuracy.bd(fraction).multiply(Accuracy.norm(r0));
        return Double.isFinite(md) && Accuracy.bd(md).compareTo(limit.multiply(BigDecimal.ONE.subtract(Accuracy.bd(4 * Accuracy.U)))) >= 0;
    }

    private static void invariant(Invariants inv, double[] r, double[] v, double mu, String context) {
        assertNotNull(inv, context + ": missing");
        BigDecimal e = Accuracy.energy(r, v, mu);
        double rn = Accuracy.norm(r).doubleValue();
        double vn = Accuracy.norm(v).doubleValue();
        double eScale = vn * vn + mu / rn;
        double eErr = Accuracy.bd(inv.specificEnergy()).subtract(e).abs().doubleValue();
        assertTrue(eErr <= 64 * Accuracy.U * eScale,
                context + String.format(": reported energy %s differs from recomputed %s by %.3e (allowed %.3e)",
                        inv.specificEnergy(), e.doubleValue(), eErr, 64 * Accuracy.U * eScale));
        assertNotNull(inv.angularMomentum(), context + ": no angular momentum");
        BigDecimal[] h = Accuracy.h(r, v);
        double hErr = Accuracy.dist(Accuracy.arr(inv.angularMomentum()), h);
        assertTrue(hErr <= 64 * Accuracy.U * rn * vn,
                context + String.format(": reported h differs from recomputed r x v by %.3e (allowed %.3e)",
                        hErr, 64 * Accuracy.U * rn * vn));
    }

    // ------------------------------------------------------------------ result validity

    /**
     * Contract, "Result validity" (P7), k = 16, for any success under any supported settings,
     * inside or outside the range: finite state, elapsed time bit-identical, reported minimum
     * distance >= f |r0|, energy and angular-momentum drift (exact, from the returned state)
     * within the runtime thresholds. Returns null if valid, else a description.
     */
    public static String validity(double[] r0, double[] v0, double mu, double dt, double fraction, PropagationResult.Success s) {
        if (s.state() == null || !Accuracy.finite(s.state())) {
            return "non-finite state: " + Accuracy.describe(s);
        }
        if (Double.doubleToRawLongBits(s.elapsedTime()) != Double.doubleToRawLongBits(dt)) {
            return "elapsedTime " + s.elapsedTime() + " != requested " + dt;
        }
        Diagnostics d = s.diagnostics();
        if (d == null) {
            return "no diagnostics";
        }
        BigDecimal r0n = Accuracy.norm(r0);
        double md = d.minimumDistanceInSpan();
        if (!atLeastFractionOfR0(md, r0, fraction)) {
            return "minimumDistanceInSpan " + md + " < f|r0| " + Accuracy.bd(fraction).multiply(r0n).doubleValue();
        }
        double[] rf = Accuracy.arr(s.state().position());
        double[] vf = Accuracy.arr(s.state().velocity());
        BigDecimal rfn = Accuracy.norm(rf);
        if (rfn.signum() == 0) {
            return "returned position is the centre";
        }
        BigDecimal minR = r0n.min(rfn);
        BigDecimal de = Accuracy.energy(rf, vf, mu).subtract(Accuracy.energy(r0, v0, mu)).abs();
        double eDrift = de.multiply(minR).divide(Accuracy.bd(mu), Accuracy.MC).doubleValue();
        BigDecimal vf2 = Accuracy.sq(vf);
        double eLimit = 16 * (1e-10 + 1e-14 * (vf2.multiply(minR).divide(Accuracy.bd(mu), Accuracy.MC).doubleValue() + 1));
        BigDecimal[] h0 = Accuracy.h(r0, v0);
        BigDecimal[] hf = Accuracy.h(rf, vf);
        BigDecimal[] dh = new BigDecimal[3];
        BigDecimal h0sq = BigDecimal.ZERO;
        for (int i = 0; i < 3; i++) {
            dh[i] = hf[i].subtract(h0[i]);
            h0sq = h0sq.add(h0[i].multiply(h0[i]));
        }
        BigDecimal h0n = h0sq.sqrt(Accuracy.MC);
        double hDrift = sqrt(dh).divide(h0n, Accuracy.MC).doubleValue();
        double hLimit = 16 * (1e-10 + 1e-14 * rfn.multiply(Accuracy.norm(vf)).divide(h0n, Accuracy.MC).doubleValue());
        if (!(eDrift <= eLimit) || !(hDrift <= hLimit)) {
            return String.format("breaks the runtime validity thresholds: energy drift %.3e (limit %.3e), h drift %.3e (limit %.3e): %s",
                    eDrift, eLimit, hDrift, hLimit, Accuracy.describe(s));
        }
        return null;
    }

    private static BigDecimal sqrt(BigDecimal[] a) {
        BigDecimal s = BigDecimal.ZERO;
        for (BigDecimal x : a) {
            s = s.add(x.multiply(x));
        }
        return s.sqrt(Accuracy.MC);
    }

    public static void valid(double[] r0, double[] v0, double mu, double dt, double fraction, PropagationResult.Success s, String context) {
        String p = validity(r0, v0, mu, dt, fraction, s);
        assertNull(p, () -> context + ": result validity (P7): " + p);
    }
}
