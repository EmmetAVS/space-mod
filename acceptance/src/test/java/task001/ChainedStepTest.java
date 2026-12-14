package task001;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.orbit.StateVector;

/**
 * Repeated small steps (contract, "Repeated small steps"). The analytical circular,
 * elliptical (e = 0.5) and hyperbolic (e = 1.5) cases are advanced in steps of 1/20 s,
 * feeding each result into the next call. At 1 step, 1 s, 1 min, 1 h and 1 day the chained
 * result is compared with the exact state at n x 0.05 s (independent generator) and must meet
 * the targets of a single call of that total duration; 30 days (51 840 000 steps) is reported
 * only. The difference from a single call is reported (build/reports/acceptance/chained-steps.txt).
 */
class ChainedStepTest {

    static final double STEP = 0.05;
    static final int[] CHECKPOINTS = {1, 20, 1200, 72000, 1728000, 51840000};
    static final int REPORT_ONLY = 51840000;

    @Test
    void circularAndElliptical() {
        List<String> report = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        report.add("Chained 1/20 s steps vs exact state and vs a single call over the same total");
        report.add(String.format("%-6s %9s %14s %14s %14s %14s %12s", "orbit", "steps", "chain |dr| m", "single |dr| m",
                "chain-single m", "chain |dv| m/s", "limit m"));
        Engine e = Engines.standard();
        for (String orbit : List.of("circ", "ell", "hyp")) {
            Fixture first = Fixture.byId("chained-" + orbit + "-1");
            StateVector s = first.initial();
            int done = 0;
            for (int n : CHECKPOINTS) {
                while (done < n) {
                    s = Checks.success(e.propagate(s, first.mu(), STEP), orbit + " step " + (done + 1)).state();
                    done++;
                }
                Fixture f = Fixture.byId("chained-" + orbit + "-" + n);
                Accuracy.Measured chain = Accuracy.measure(f.r0(), f.v0(), f.mu(), s, f.r(), f.v());
                StateVector single = Checks.success(e.propagate(f.initial(), f.mu(), f.dt()), orbit + " single").state();
                Accuracy.Measured one = Accuracy.measure(f.r0(), f.v0(), f.mu(), single, f.r(), f.v());
                double diff = Accuracy.dist(Accuracy.arr(s.position()), Accuracy.arr(single.position()));
                Accuracy.Limits lim = Accuracy.limits(f);
                report.add(String.format("%-6s %9d %14.3e %14.3e %14.3e %14.3e %12.3e", orbit, n, chain.pos(), one.pos(), diff,
                        chain.vel(), lim.pos()));
                List<String> v = Accuracy.violations(chain, lim);
                if (n == REPORT_ONLY) {
                    report.add("       (30 days: reported only" + (v.isEmpty() ? "" : "; exceeds the 1-call target: " + String.join("; ", v)) + ")");
                } else if (!v.isEmpty()) {
                    problems.add(orbit + " after " + n + " chained steps: " + String.join("; ", v));
                }
            }
        }
        Reports.write("chained-steps.txt", report);
        assertTrue(problems.isEmpty(), String.join("\n", problems) + "\n" + String.join("\n", report));
    }
}
