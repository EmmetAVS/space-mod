package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Exact near-radial classification (ExecPlan D30, Milestone 8; task spec decision P3): no
 * tolerance band, equality succeeds, and the decision agrees with an independent 80-digit
 * classification on spans placed within a few ulps of the boundary.
 */
class NearRadialClassifierTest {

    record Row(String id, double mu, Vector3 r, Vector3 v, double dt, double f,
            boolean inside) {
    }

    private static List<Row> boundaryRows() {
        return rows("near_radial_boundary.csv");
    }

    static List<Row> rows(String fixture) {
        List<Row> rows = new ArrayList<>();
        try (InputStream in = NearRadialClassifierTest.class
                .getResourceAsStream("/reference/" + fixture);
                BufferedReader b = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            b.readLine();
            for (String line = b.readLine(); line != null; line = b.readLine()) {
                String[] p = line.split(",");
                double[] x = new double[10];
                for (int i = 1; i <= 10; i++) {
                    x[i - 1] = Double.parseDouble(p[i]);
                }
                rows.add(new Row(p[0], x[0], new Vector3(x[1], x[2], x[3]),
                        new Vector3(x[4], x[5], x[6]), x[7], x[8], p[10].equals("1")));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows;
    }

    @Test
    void agreesWithIndependentReferenceAtTheBoundary() {
        List<Row> rows = boundaryRows();
        assertEquals(2500, rows.size());
        List<String> wrong = new ArrayList<>();
        for (Row row : rows) {
            NearRadialClassifier.Result got = NearRadialClassifier.classify(row.r, row.v, row.mu,
                    row.f, row.dt);
            boolean inside = got == NearRadialClassifier.Result.INSIDE;
            if (inside != row.inside || got == NearRadialClassifier.Result.OUTSIDE_UNDECIDED) {
                wrong.add(row.id + " expected inside=" + row.inside + " got " + got);
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + " mismatches, first: " + wrong);
    }

    @Test
    void propagateFailsExactlyWhenTheReferenceSaysInside() {
        int checked = 0;
        for (Row row : boundaryRows()) {
            if (row.f != 1e-6 || checked >= 400) {
                continue;
            }
            checked++;
            PropagationResult res = new KeplerPropagator()
                    .propagate(new StateVector(row.r, row.v), row.mu, row.dt);
            if (row.inside) {
                PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                        res, row.id);
                assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, f.reason(), row.id);
            } else if (res instanceof PropagationResult.Failure f) {
                assertTrue(f.reason() != FailureReason.UNSUPPORTED_MIN_DISTANCE,
                        row.id + " must not fail the near-radial rule");
            }
        }
        assertTrue(checked > 300);
    }

    /**
     * r₀ = (4, 0, 0), v₀ = (−0.5, 0.5, 0), μ = 1, f = 0.5: a parabola (α = 0 exactly) with
     * p = 4, so r_p = 2 = f·|r₀| exactly. A span through periapsis (t_p = 16/3) touches c but does
     * not go below it, so it succeeds; one ulp less angular momentum goes below and fails.
     */
    @Test
    void equalitySucceedsAndOneUlpInsideFails() {
        Vector3 r = new Vector3(4, 0, 0);
        Vector3 v = new Vector3(-0.5, 0.5, 0);
        assertFalse(NearRadialClassifier.periapsisInside(r, v, 1.0, 0.5));
        assertEquals(NearRadialClassifier.Result.OUTSIDE,
                NearRadialClassifier.classify(r, v, 1.0, 0.5, 10.0));
        Vector3 vLess = new Vector3(-0.5, Math.nextDown(0.5), 0);
        assertTrue(NearRadialClassifier.periapsisInside(r, vLess, 1.0, 0.5));
        assertEquals(NearRadialClassifier.Result.INSIDE,
                NearRadialClassifier.classify(r, vLess, 1.0, 0.5, 10.0));
        // A span that ends before reaching radius c is outside even with r_p < c.
        assertEquals(NearRadialClassifier.Result.OUTSIDE,
                NearRadialClassifier.classify(r, vLess, 1.0, 0.5, 1.0));
        KeplerPropagator p = new KeplerPropagator(new SolverSettings(64, 0x1p-51, 0.5));
        assertInstanceOf(PropagationResult.Success.class,
                p.propagate(new StateVector(r, v), 1.0, 10.0));
        PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                p.propagate(new StateVector(r, vLess), 1.0, 10.0));
        assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, f.reason());
    }

    @Test
    void ordinaryWorkloadNeverReachesTheSlowPaths() {
        long stage2 = NearRadialClassifier.STAGE2.get();
        long exact = NearRadialClassifier.EXACT_STAGE1.get();
        KeplerPropagator p = new KeplerPropagator();
        for (ReferenceFixtures.Case c : ReferenceFixtures.load("envelope.csv")) {
            p.propagate(c.initial(), c.mu(), c.dt());
        }
        // Other tests may run concurrently, so only this thread's effect is bounded loosely:
        // the envelope contains no near-radial span, hence no stage-2 or exact stage-1 work.
        assertTrue(NearRadialClassifier.STAGE2.get() - stage2 < 10);
        assertTrue(NearRadialClassifier.EXACT_STAGE1.get() - exact < 10);
    }

    @Test
    void deepCrossingsFailWithTheNearRadialReasonNotANumericalOne() {
        // The audit's C1 population: periapsis 1e-17 to 1e-7 of |r₀|, crossed well inside the span.
        double mu = 3.986004418e14;
        double r0 = 7e6;
        java.util.Random rnd = new java.util.Random(1);
        KeplerPropagator p = new KeplerPropagator();
        int n = 0;
        for (int i = 0; i < 3000; i++) {
            double frac = Math.pow(10, -7 - 10 * rnd.nextDouble());
            double e = rnd.nextInt(3) == 0 ? 1.0 : (rnd.nextBoolean()
                    ? 1 - Math.pow(10, -1 - 8 * rnd.nextDouble())
                    : 1 + Math.pow(10, -1 - 8 * rnd.nextDouble()));
            double rp = frac * r0;
            double pp = rp * (1 + e);
            double vt = Math.sqrt(mu * pp) / r0;
            double vr2 = mu * (2 / r0 - (1 - e * e) / pp) - vt * vt;
            if (!(vr2 > 0)) {
                continue;
            }
            double vr = -Math.sqrt(vr2);
            double dt = r0 / -vr * (1.5 + rnd.nextDouble());
            StateVector s = new StateVector(new Vector3(r0, 0, 0), new Vector3(vr, vt, 0));
            if (rnd.nextBoolean()) {
                s = new StateVector(s.position(), s.velocity().scale(-1));
                dt = -dt;
            }
            PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                    p.propagate(s, mu, dt));
            assertEquals(FailureReason.UNSUPPORTED_MIN_DISTANCE, f.reason(), "case " + i);
            n++;
        }
        assertTrue(n > 1000);
    }
}
