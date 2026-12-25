package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Convergence under the solver's control parameters: the error is non-increasing as the
 * tolerance tightens and meets the limits at the default; capping the iteration count shows the
 * super-linear drop and then the plateau at the rounding floor. Sequences are printed.
 */
class SolverConvergenceTest {

    private static ReferenceFixtures.Case find(String file, String id) {
        return ReferenceFixtures.load(file).stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow();
    }

    private static double error(ReferenceFixtures.Case c, PropagationResult r) {
        if (r instanceof PropagationResult.Success ok) {
            return ok.state().position().minus(c.expected().position()).norm();
        }
        return Double.POSITIVE_INFINITY;
    }

    @ParameterizedTest
    @ValueSource(strings = {"spec_cases.csv:elliptic_table1_pos",
        "near_one.csv:e1m1e-6_nu-120_1d_pos"})
    void errorDecreasesAsToleranceTightens(String ref) {
        String[] p = ref.split(":");
        ReferenceFixtures.Case c = find(p[0], p[1]);
        double floor = c.limits().position() / 10;
        double previous = Double.POSITIVE_INFINITY;
        StringBuilder log = new StringBuilder(c.id() + " tolerance sweep:");
        for (double tol : List.of(1e-2, 1e-4, 1e-8, 1e-12, SolverSettings.DEFAULT
                .relativeTolerance())) {
            KeplerPropagator prop = new KeplerPropagator(new SolverSettings(64, tol, 1e-6));
            double err = error(c, prop.propagate(c.initial(), c.mu(), c.dt()));
            log.append(String.format(" tol=%.1e err=%.3e m;", tol, err));
            assertTrue(err <= Math.max(previous, floor),
                    () -> "error increased: " + log);
            previous = err;
        }
        System.out.println(log);
        PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class,
                new KeplerPropagator().propagate(c.initial(), c.mu(), c.dt()));
        AccuracyLimits.Errors e =
                AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
        assertNull(c.limits().violation(e));
    }

    @ParameterizedTest
    @ValueSource(strings = {"spec_cases.csv:elliptic_table1_pos",
        "near_one.csv:e1m1e-6_nu-120_1d_pos"})
    void iterationCapShowsConvergence(String ref) {
        String[] p = ref.split(":");
        ReferenceFixtures.Case c = find(p[0], p[1]);
        StringBuilder log = new StringBuilder(c.id() + " iteration cap:");
        boolean reached = false;
        for (int cap = 1; cap <= 64 && !reached; cap++) {
            KeplerPropagator prop = new KeplerPropagator(new SolverSettings(cap, 0x1p-51, 1e-6));
            PropagationResult r = prop.propagate(c.initial(), c.mu(), c.dt());
            if (r instanceof PropagationResult.Failure f) {
                log.append(" ").append(cap).append("=").append(f.reason()).append(";");
            } else {
                log.append(String.format(" %d=%.3e m;", cap, error(c, r)));
                reached = true;
            }
        }
        System.out.println(log);
        assertTrue(reached, log::toString);
    }

    /**
     * CORE-13 report R001: spans of some 10⁵ revolutions that succeed with three iterations, and
     * did so before CORE-13. Removing their periods more precisely must not change what the first
     * solve starts from, or it needs a fourth. The result is the one the default limit gives.
     */
    @ParameterizedTest
    @CsvSource({
        "6732.133174351573, -4205.5519582792695, 17261.147296954605, 111819.78461303466,"
                + " 73409.30480967506, -30194.113037879048, -61503.413795166394",
        "-877.1485349505015, 8649.450354825847, 5251.12168495043, -156337.6163635107,"
                + " 39405.78298879728, -90207.50193455062, -73664.4121521387",
        "12446.920900826524, -1925.9947674630246, -60.940740446892576, -25600.465436308816,"
                + " -122508.25474990463, 113284.19985955927, 80590.33742187975"})
    void preciseSpansNeedNoExtraIteration(double x, double y, double z, double vx, double vy,
            double vz, double dt) {
        KeplerPropagator three = new KeplerPropagator(new SolverSettings(3, 0x1p-51, 1e-6));
        StateVector initial = new StateVector(new Vector3(x, y, z), new Vector3(vx, vy, vz));
        PropagationResult.Success capped = assertInstanceOf(PropagationResult.Success.class,
                three.propagate(initial, 3.98600435507e14, dt));
        PropagationResult.Success full = assertInstanceOf(PropagationResult.Success.class,
                new KeplerPropagator().propagate(initial, 3.98600435507e14, dt));
        assertEquals(full.state(), capped.state());
    }
}
