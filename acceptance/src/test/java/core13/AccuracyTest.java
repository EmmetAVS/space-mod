package core13;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import task001.Accuracy;
import task001.Checks;

/** R2: CORE-01's accuracy targets against 110-digit reference states. */
class AccuracyTest {
    private static final List<Cases.Case> ALL = Cases.load("accuracy.csv");

    static void check(List<Cases.Case> cases, String what) {
        var bad = new Cases.Failures();
        Map<String, Double> worst = new TreeMap<>();
        var watch = new Watch(bad);
        cases.parallelStream().forEach(c -> {
            var settings = new SolverSettings(64, 0x1p-51, c.fraction());
            PropagationResult got = watch.call(c.describe(),
                () -> new KeplerPropagator(settings).propagate(c.state(), c.mu(), c.dt()));
            if (got == null) {
                return;
            }
            if (!(got instanceof PropagationResult.Success s)) {
                bad.add(c.describe() + ": must succeed, got " + Accuracy.describe(got));
                return;
            }
            double factor = c.periods() >= 0 ? Math.min(Math.max(c.periods(), 1), 100) : 1;
            var limits = Accuracy.limits(c.r0(), c.v0(), Accuracy.toDoubles(c.r()), Accuracy.toDoubles(c.v()), c.mu(),
                factor, c.kappaR(), c.kappaV());
            var measured = Accuracy.measure(c.r0(), c.v0(), c.mu(), s.state(), c.r(), c.v());
            double ratio = Math.max(Math.max(measured.pos() / limits.pos(), measured.vel() / limits.vel()),
                Math.max(measured.drift().energySpec() / limits.energy(), measured.drift().h() / limits.h()));
            synchronized (worst) {
                worst.merge(c.group(), ratio, Math::max);
            }
            var violations = Accuracy.violations(measured, limits);
            if (!violations.isEmpty()) {
                bad.add(c.describe() + ": error/limit " + ratio + "; " + String.join("; ", violations));
            }
            if (Checks.clearlyInside(c.r0(), c.mu(), c.e(), c.dt()) && !s.diagnostics().accuracyGuaranteed()) {
                bad.add(c.describe() + ": accuracyGuaranteed is false inside the supported range");
            }
            String invalid = Checks.validity(c.r0(), c.v0(), c.mu(), c.dt(), c.fraction(), s);
            if (invalid != null && !invalid.isEmpty()) {
                bad.add(c.describe() + ": " + invalid);
            }
        });
        watch.finish();
        System.out.println(what + ": " + cases.size() + " cases, worst error/limit " + worst);
        bad.check(what);
    }

    @Test
    void specCases() {
        check(ALL.stream().filter(c -> c.group().equals("spec")).toList(), "R2 cases D to G");
    }

    @Test
    void sampledCases() {
        check(ALL.stream().filter(c -> !c.group().equals("spec")).toList(), "R2 sampled cases");
    }
}
