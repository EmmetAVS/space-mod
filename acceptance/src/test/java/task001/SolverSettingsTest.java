package task001;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.orbit.FailureReason;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * SolverSettings and the guarantees per setting (contract P6, "Programming interface",
 * "Solver convergence"):
 *
 * <ul>
 *   <li>DEFAULT = (64, 2^-51, 1e-6); invalid settings and minimumDistanceFraction < 1e-6
 *       throw IllegalArgumentException; nulls throw NullPointerException.
 *   <li>Convergence: tightening relativeTolerance through {1e-2, 1e-4, 1e-8, 1e-12, default}
 *       does not increase the position error (beyond the rounding and conditioning terms of
 *       the target), and the default meets the targets.
 *   <li>Tolerances tighter than the default keep full guarantees.
 *   <li>Any maxIterations >= 1: a success meets the targets; otherwise SOLVER_NOT_CONVERGED.
 *   <li>Diagnostic mode (tolerance in (2^-51, 1)): result validity holds, accuracyGuaranteed
 *       is false, the near-radial rule still applies.
 * </ul>
 */
class SolverSettingsTest {

    static final double FULL = 0x1p-51;

    static SolverSettings tol(double t) {
        SolverSettings d = SolverSettings.DEFAULT;
        return new SolverSettings(d.maxIterations(), t, d.minimumDistanceFraction());
    }

    static SolverSettings iters(int n) {
        SolverSettings d = SolverSettings.DEFAULT;
        return new SolverSettings(n, d.relativeTolerance(), d.minimumDistanceFraction());
    }

    static List<Fixture> nonYear() {
        return Fixture.where(f -> !f.group().equals("year"));
    }

    static List<Fixture> hardCases() {
        List<Fixture> c = new ArrayList<>();
        c.addAll(Fixture.where(f -> f.group().equals("spec") && f.conic().equals("ELLIPTIC") && f.periods() > 99));
        c.addAll(Fixture.where(f -> f.group().equals("spec") && f.conic().equals("HYPERBOLIC")));
        c.add(Fixture.byId("near1-e1+1e-6-pre-through-6000.0"));
        c.add(Fixture.byId("near1-e1-1e-6-pre-through-6000.0"));
        c.add(Fixture.byId("radial-ell-q2-through"));
        c.addAll(Fixture.where(f -> f.group().equals("long30") && f.id().contains("hyp")));
        c.addAll(Fixture.where(f -> f.group().equals("boundary") && f.expectSuccess() && f.id().contains("through")));
        return c;
    }

    /** Rounding and conditioning part of the position target: 1e-14 R + 8 kappa_pos + 16 u R. */
    static double slack(Fixture f) {
        double r = Math.max(Accuracy.norm(f.r0()).doubleValue(), Accuracy.norm(Accuracy.toDoubles(f.r())).doubleValue());
        return 1e-14 * r + 8 * f.kappaR() + 16 * Accuracy.U * r;
    }

    @Test
    void defaultsAndValidation() {
        assertEquals(new SolverSettings(64, FULL, 1e-6), SolverSettings.DEFAULT, "DEFAULT = (64, 2^-51, 1e-6)");
        Object[][] bad = {
            {0, FULL, 1e-6}, {-1, FULL, 1e-6}, {Integer.MIN_VALUE, FULL, 1e-6},
            {64, Double.NaN, 1e-6}, {64, 0.0, 1e-6}, {64, -0.0, 1e-6}, {64, -1e-10, 1e-6}, {64, 1.0, 1e-6}, {64, 1.5, 1e-6},
            {64, Double.POSITIVE_INFINITY, 1e-6}, {64, Double.NEGATIVE_INFINITY, 1e-6},
            {64, FULL, Double.NaN}, {64, FULL, -1e-6}, {64, FULL, 0.0}, {64, FULL, -0.0}, {64, FULL, Math.nextDown(1e-6)},
            {64, FULL, 1e-7}, {64, FULL, 1.0}, {64, FULL, 2.0}, {64, FULL, Double.POSITIVE_INFINITY},
        };
        List<String> problems = new ArrayList<>();
        for (Object[] b : bad) {
            try {
                new SolverSettings((Integer) b[0], (Double) b[1], (Double) b[2]);
                problems.add(java.util.Arrays.toString(b) + " accepted; must throw IllegalArgumentException");
            } catch (IllegalArgumentException expected) {
                // contract
            } catch (RuntimeException other) {
                problems.add(java.util.Arrays.toString(b) + " threw " + other + " instead of IllegalArgumentException");
            }
        }
        Object[][] good = {
            {1, FULL, 1e-6}, {64, Double.MIN_VALUE, 1e-6}, {64, Math.nextDown(1.0), Math.nextDown(1.0)},
            {Integer.MAX_VALUE, FULL, 0.5}, {64, Math.nextUp(FULL), 1e-6},
        };
        for (Object[] g : good) {
            try {
                new KeplerPropagator(new SolverSettings((Integer) g[0], (Double) g[1], (Double) g[2]));
            } catch (RuntimeException e) {
                problems.add(java.util.Arrays.toString(g) + " rejected: " + e);
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void nullsAreProgrammingErrors() {
        Vector3 r = new Vector3(7e6, 0, 0);
        Vector3 v = new Vector3(0, 7546.053290107542, 0);
        assertThrows(NullPointerException.class, () -> new KeplerPropagator(null), "new KeplerPropagator(null)");
        assertThrows(NullPointerException.class, () -> new StateVector(null, v), "StateVector(null, v)");
        assertThrows(NullPointerException.class, () -> new StateVector(r, null), "StateVector(r, null)");
        assertThrows(NullPointerException.class, () -> new KeplerPropagator().propagate(null, 3.986004418e14, 1.0),
                "propagate(null, ...)");
        assertDoesNotThrow(() -> new KeplerPropagator().propagate(new StateVector(r, v), Double.NaN, Double.NaN),
                "invalid values never throw");
    }

    @Test
    void convergenceAsToleranceTightens() {
        double[] tols = {1e-2, 1e-4, 1e-8, 1e-12, SolverSettings.DEFAULT.relativeTolerance()};
        List<String> report = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        report.add("Position error (m) [iterations] by relativeTolerance 1e-2, 1e-4, 1e-8, 1e-12, default");
        for (Fixture f : hardCases()) {
            Accuracy.Limits lim = Accuracy.limits(f);
            StringBuilder line = new StringBuilder(String.format("%-44s", f.id()));
            double prev = Double.NaN;
            for (int i = 0; i < tols.length; i++) {
                SolverSettings set = tol(tols[i]);
                boolean last = i == tols.length - 1;
                PropagationResult r = Engines.with(set).propagate(f.initial(), f.mu(), f.dt());
                if (r instanceof PropagationResult.Success s) {
                    String p = Checks.validity(f.r0(), f.v0(), f.mu(), f.dt(), set.minimumDistanceFraction(), s);
                    if (p != null) {
                        problems.add(f.id() + " tol " + tols[i] + ": " + p);
                        continue;
                    }
                    boolean guaranteed = Checks.accuracyGuaranteed(s.diagnostics());
                    if (guaranteed != last && (last ? Checks.clearlyInside(f.r0(), f.mu(), f.eccentricity(), f.dt()) : true)) {
                        problems.add(f.id() + " tol " + tols[i] + ": accuracyGuaranteed " + guaranteed);
                    }
                    Accuracy.Measured m = Accuracy.measure(f.r0(), f.v0(), f.mu(), s.state(), f.r(), f.v());
                    line.append(String.format(" %9.2e[%d]", m.pos(), s.diagnostics().iterations()));
                    if (!Double.isNaN(prev) && m.pos() > prev + slack(f)) {
                        problems.add(String.format("%s: error grew from %.3e to %.3e when tolerance tightened to %.1e", f.id(), prev,
                                m.pos(), tols[i]));
                    }
                    prev = m.pos();
                    if (last) {
                        List<String> v = Accuracy.violations(m, lim);
                        if (!v.isEmpty()) {
                            problems.add(f.id() + " at default tolerance: " + String.join("; ", v));
                        }
                    }
                } else {
                    var fl = (PropagationResult.Failure) r;
                    line.append(String.format(" %13s", fl.reason()));
                    if (last || (fl.reason() != FailureReason.SOLVER_NOT_CONVERGED && fl.reason() != FailureReason.NUMERICAL_FAILURE)) {
                        problems.add(f.id() + " tol " + tols[i] + ": " + Accuracy.describe(r));
                    }
                }
            }
            report.add(line.toString());
        }
        Reports.write("convergence.txt", report);
        assertTrue(problems.isEmpty(), String.join("\n", problems) + "\n" + String.join("\n", report));
    }

    /** relativeTolerance in (0, 2^-51] gives full guarantees, so tighter than default must still meet the targets. */
    @Test
    void tighterTolerancesKeepFullGuarantees() {
        List<String> problems = new ArrayList<>();
        List<Fixture> cases = new ArrayList<>(hardCases());
        cases.addAll(Fixture.where(f -> f.group().equals("spec3d") || f.group().equals("parabola")));
        for (double t : new double[] {0x1p-52, 1e-20, Double.MIN_VALUE}) {
            SolverSettings set = tol(t);
            Engine e = Engines.with(set);
            for (Fixture f : cases) {
                try {
                    var s = Checks.success(e.propagate(f.initial(), f.mu(), f.dt()), f.id() + " tol " + t);
                    List<String> v = Accuracy.violations(Accuracy.measure(f.r0(), f.v0(), f.mu(), s.state(), f.r(), f.v()),
                            Accuracy.limits(f));
                    assertTrue(v.isEmpty(), f.id() + " tol " + t + ": " + String.join("; ", v));
                    Checks.diagnostics(s, f.initial(), f.mu(), set, f.id() + " tol " + t);
                    if (Checks.clearlyInside(f.r0(), f.mu(), f.eccentricity(), f.dt())) {
                        assertTrue(Checks.accuracyGuaranteed(s.diagnostics()), f.id() + " tol " + t + ": accuracyGuaranteed false");
                    }
                } catch (AssertionError ex) {
                    problems.add(ex.getMessage());
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.size() + " problems:\n" + String.join("\n", problems.subList(0, Math.min(20, problems.size()))));
    }

    @Test
    void iterationLimitNeverYieldsAnInaccurateSuccess() {
        List<String> problems = new ArrayList<>();
        List<String> report = new ArrayList<>();
        for (int n : new int[] {1, 2, 4}) {
            SolverSettings set = iters(n);
            Engine e = Engines.with(set);
            int ok = 0;
            int failed = 0;
            for (Fixture f : nonYear()) {
                PropagationResult r = e.propagate(f.initial(), f.mu(), f.dt());
                String ctx = f.id() + " maxIterations=" + n;
                try {
                    if (!f.expectSuccess()) {
                        Checks.failure(r, FailureReason.UNSUPPORTED_MIN_DISTANCE, ctx);
                        continue;
                    }
                    if (r instanceof PropagationResult.Success s) {
                        ok++;
                        Checks.success(r, ctx);
                        List<String> v = Accuracy.violations(Accuracy.measure(f.r0(), f.v0(), f.mu(), s.state(), f.r(), f.v()),
                                Accuracy.limits(f));
                        assertTrue(v.isEmpty(), ctx + " inaccurate success: " + String.join("; ", v));
                        Checks.valid(f.r0(), f.v0(), f.mu(), f.dt(), set.minimumDistanceFraction(), s, ctx);
                    } else {
                        failed++;
                        Checks.failure(r, FailureReason.SOLVER_NOT_CONVERGED, ctx);
                    }
                } catch (AssertionError ex) {
                    problems.add(ex.getMessage());
                }
            }
            report.add("maxIterations=" + n + ": " + ok + " successes, " + failed + " SOLVER_NOT_CONVERGED");
        }
        Reports.write("iteration-limit.txt", report);
        assertTrue(problems.isEmpty(), problems.size() + " problems:\n" + String.join("\n", problems.subList(0, Math.min(20, problems.size())))
                + "\n" + String.join("\n", report));
    }

    @Test
    void diagnosticModeKeepsResultValidity() {
        List<String> problems = new ArrayList<>();
        List<String> report = new ArrayList<>();
        for (double t : new double[] {1e-3, 0.5, Math.nextDown(1.0)}) {
            SolverSettings set = tol(t);
            Engine e = Engines.with(set);
            int ok = 0;
            int failed = 0;
            for (Fixture f : nonYear()) {
                PropagationResult r = e.propagate(f.initial(), f.mu(), f.dt());
                String ctx = f.id() + " tol " + t;
                try {
                    if (!f.expectSuccess()) {
                        Checks.failure(r, FailureReason.UNSUPPORTED_MIN_DISTANCE, ctx);
                    } else if (r instanceof PropagationResult.Success s) {
                        ok++;
                        Checks.success(r, ctx);
                        Checks.valid(f.r0(), f.v0(), f.mu(), f.dt(), set.minimumDistanceFraction(), s, ctx);
                        assertEquals(set, s.diagnostics().settings(), ctx + ": settings in diagnostics");
                        assertTrue(!Checks.accuracyGuaranteed(s.diagnostics()), ctx + ": accuracyGuaranteed true in diagnostic mode");
                    } else {
                        failed++;
                        var fl = (PropagationResult.Failure) r;
                        assertTrue(fl.reason() == FailureReason.SOLVER_NOT_CONVERGED || fl.reason() == FailureReason.NUMERICAL_FAILURE,
                                ctx + ": " + Accuracy.describe(r));
                        Checks.failureDiagnostics(fl, ctx);
                    }
                } catch (AssertionError ex) {
                    problems.add(ex.getMessage());
                }
            }
            report.add("relativeTolerance=" + t + ": " + ok + " successes, " + failed + " explicit failures");
        }
        Reports.write("diagnostic-mode.txt", report);
        assertTrue(problems.isEmpty(), problems.size() + " problems:\n" + String.join("\n", problems.subList(0, Math.min(20, problems.size())))
                + "\n" + String.join("\n", report));
    }
}
