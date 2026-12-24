package core13;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.orbit.FailureReason;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import task001.Accuracy;
import task001.Checks;

/**
 * R1: the near-radial rule at every fraction, on spans classified at 110 digits, and the time one
 * call may take. Successes also meet the accuracy targets (R2).
 */
class RuleTest {
    private static final double LIMIT_SECONDS = 0.5;

    private static final List<Cases.Case> ALL = Cases.load("rule.csv");

    private static PropagationResult run(Cases.Case c) {
        return new KeplerPropagator(new SolverSettings(64, 0x1p-51, c.fraction())).propagate(c.state(), c.mu(), c.dt());
    }

    private static double seconds(Cases.Case c) {
        long start = System.nanoTime();
        run(c);
        return (System.nanoTime() - start) * 1e-9;
    }

    /** The outcome alone; {@code null} if it is right. */
    private static String wrong(Cases.Case c, PropagationResult got) {
        if (c.fails()) {
            return got instanceof PropagationResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE
                ? null : "must fail with UNSUPPORTED_MIN_DISTANCE, got " + Accuracy.describe(got);
        }
        if (got instanceof PropagationResult.Success) {
            return null;
        }
        var reason = ((PropagationResult.Failure) got).reason();
        // Outside the supported range a numerical failure is allowed, a refusal by the rule is not.
        return c.supported() || reason == FailureReason.UNSUPPORTED_MIN_DISTANCE
            ? "must not be refused, got " + Accuracy.describe(got) : null;
    }

    private static void classify(List<Cases.Case> cases, String what) {
        var bad = new Cases.Failures();
        var watch = new Watch(bad);
        cases.parallelStream().forEach(c -> {
            PropagationResult got = watch.call(c.describe(), () -> run(c));
            if (got == null) {
                return;
            }
            String wrong = wrong(c, got);
            if (wrong != null) {
                bad.add(c.describe() + ": " + wrong);
            } else if (got instanceof PropagationResult.Failure f) {
                Checks.failureDiagnostics(f, c.id());
            }
        });
        watch.finish();
        bad.check(what);
    }

    @Test
    void specCases() {
        classify(ALL.stream().filter(c -> c.group().equals("spec")).toList(), "R1 cases A to C");
    }

    @Test
    void insideTheSupportedRange() {
        var cases = ALL.stream().filter(c -> c.group().equals("rule")).toList();
        assertTrue(cases.size() > 8000, "suite defect");
        classify(cases, "R1");
    }

    @Test
    void outsideTheSupportedRange() {
        classify(ALL.stream().filter(c -> c.group().equals("outside")).toList(), "R1 outside the supported range");
    }

    @Test
    void successesAreAccurate() {
        AccuracyTest.check(ALL.stream().filter(c -> !c.fails() && c.supported()).toList(), "R2 on R1's spans");
    }

    /** One call at a time, on a warm machine; a slow call is repeated so that a pause does not count. */
    @Test
    void oneCallTakesAtMostHalfASecond() {
        var cases = ALL.stream().filter(Cases.Case::supported).toList();
        var bad = new Cases.Failures();
        var watch = new Watch(bad);
        double worst = 0;
        String slowest = "";
        for (int round = 0; round < 2; round++) {     // the first warms up
            for (Cases.Case c : cases) {
                Double t = watch.call(c.describe(), () -> seconds(c));
                for (int again = 0; again < 3 && t != null && t > LIMIT_SECONDS; again++) {
                    t = watch.call(c.describe(), () -> seconds(c));
                }
                if (round > 0 && t != null && t > worst) {
                    worst = t;
                    slowest = c.describe();
                }
                if (round > 0 && t != null && t > LIMIT_SECONDS) {
                    bad.add(t + " s: " + c.describe());
                }
            }
        }
        watch.finish();
        System.out.println("R1 slowest call " + worst + " s: " + slowest);
        bad.check("R1 time limit");
    }
}
