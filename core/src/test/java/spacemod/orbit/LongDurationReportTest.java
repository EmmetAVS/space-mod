package spacemod.orbit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Reports (no pass limit) the errors at ±30 days and ±1 year from long.csv. Tag: slow. */
@Tag("slow")
class LongDurationReportTest {

    @Test
    void reportLongDurationErrors() {
        KeplerPropagator p = new KeplerPropagator();
        System.out.printf("%-22s %14s %14s %12s %12s%n", "case", "pos err (m)", "vel err (m/s)",
                "energy", "h drift");
        for (ReferenceFixtures.Case c : ReferenceFixtures.load("long.csv")) {
            PropagationResult r = p.propagate(c.initial(), c.mu(), c.dt());
            if (r instanceof PropagationResult.Success ok) {
                AccuracyLimits.Errors e =
                        AccuracyLimits.errors(c.initial(), ok.state(), c.expected(), c.mu());
                System.out.printf("%-22s %14.3e %14.3e %12.2e %12.2e%n", c.id(), e.position(),
                        e.velocity(), e.energyDrift(), e.angularMomentumDrift());
            } else {
                System.out.printf("%-22s %s%n", c.id(), r);
            }
        }
    }
}
