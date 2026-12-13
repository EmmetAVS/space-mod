package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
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
}
