package task001;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.orbit.FailureReason;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Durations beyond 30 days are not rejected for their length; they are outside the
 * supported range, so accuracyGuaranteed is false, and result validity holds. The error at
 * +-1 year is measured and reported (no pass limit, as the contract specifies) in
 * long-duration.txt.
 */
class LongDurationTest {

    @Test
    void oneYearIsMeasuredAndReported() {
        List<String> report = new ArrayList<>();
        report.add("Error at +-1 year (365.25 d); reported only, no limit");
        List<String> problems = new ArrayList<>();
        for (Fixture f : Fixture.where(f -> f.group().equals("year"))) {
            PropagationResult r = Engines.standard().propagate(f.initial(), f.mu(), f.dt());
            String p = outsideRangeProblem(f.r0(), f.v0(), f.mu(), f.dt(), r);
            if (p != null) {
                problems.add(f.id() + ": " + p);
            }
            if (r instanceof PropagationResult.Success s) {
                Accuracy.Measured m = Accuracy.measure(f.r0(), f.v0(), f.mu(), s.state(), f.r(), f.v());
                report.add(String.format("%-28s N=%9.2f pos %.3e m  vel %.3e m/s  dE %.3e  dh %.3e  (8 kappa_r %.3e m)", f.id(),
                        f.periods(), m.pos(), m.vel(), m.drift().energySpec(), m.drift().h(), 8 * f.kappaR()));
            } else {
                report.add(String.format("%-28s %s", f.id(), Accuracy.describe(r)));
            }
        }
        Reports.write("long-duration.txt", report);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /**
     * Beyond 30 days the input is outside the supported range: it must not be rejected for its
     * length (no INVALID_INPUT, no UNSUPPORTED_* for these non-radial, far-from-centre orbits);
     * a success must be valid (P7) with accuracyGuaranteed false; SOLVER_NOT_CONVERGED and
     * NUMERICAL_FAILURE are permitted outside the range (precedence step 5).
     */
    static String outsideRangeProblem(double[] r0, double[] v0, double mu, double dt, PropagationResult r) {
        if (r instanceof PropagationResult.Success s) {
            String p = Checks.validity(r0, v0, mu, dt, 1e-6, s);
            if (p != null) {
                return p;
            }
            return Checks.accuracyGuaranteed(s.diagnostics()) ? "accuracyGuaranteed true for a duration beyond 30 days" : null;
        }
        var f = (PropagationResult.Failure) r;
        if (f.reason() != FailureReason.SOLVER_NOT_CONVERGED && f.reason() != FailureReason.NUMERICAL_FAILURE) {
            return "rejected: " + Accuracy.describe(r);
        }
        try {
            Checks.failureDiagnostics(f, "long duration");
        } catch (AssertionError e) {
            return e.getMessage();
        }
        return null;
    }

    @Test
    void longDurationsAreNotRejected() {
        double mu = 3.986004418e14;
        StateVector[] states = {
            new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 7546.053290107542, 0)),
            new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 9241.990066306838, 0)),
            new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 11931.35787087359, 0)),
            new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 10671.730905260201, 0)),
        };
        List<String> problems = new ArrayList<>();
        for (StateVector s : states) {
            for (double years : new double[] {10, -10, 1000, -1000}) {
                double dt = years * 365.25 * 86400;
                String p = outsideRangeProblem(Accuracy.arr(s.position()), Accuracy.arr(s.velocity()), mu, dt,
                        Engines.standard().propagate(s, mu, dt));
                if (p != null) {
                    problems.add(s + " dt=" + dt + ": " + p);
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
