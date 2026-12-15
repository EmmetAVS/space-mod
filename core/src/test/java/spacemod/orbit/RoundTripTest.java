package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Propagating by t and then by −t returns the initial state within the D7/D16 limits. */
class RoundTripTest {

    static Stream<ReferenceFixtures.Case> cases() {
        List<ReferenceFixtures.Case> all = new ArrayList<>();
        all.addAll(ReferenceFixtures.load("spec_cases.csv"));
        all.addAll(ReferenceFixtures.load("rotated_cases.csv"));
        all.addAll(ReferenceFixtures.load("near_one.csv"));
        return all.stream().filter(c -> c.dt() > 0);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void forwardThenBackReturnsToStart(ReferenceFixtures.Case c) {
        KeplerPropagator p = new KeplerPropagator();
        PropagationResult.Success out = assertInstanceOf(PropagationResult.Success.class,
                p.propagate(c.initial(), c.mu(), c.dt()));
        PropagationResult.Success back = assertInstanceOf(PropagationResult.Success.class,
                p.propagate(out.state(), c.mu(), -c.dt()));
        // Expected value is the initial state; the conditioning of the return leg is that of
        // the forward leg, so the forward case's κ applies.
        AccuracyLimits limits = AccuracyLimits.of(c.initial(), c.initial(), c.mu(), c.dt(), c.period(),
                c.kappaPos(), c.kappaVel());
        AccuracyLimits.Errors e =
                AccuracyLimits.errors(c.initial(), back.state(), c.initial(), c.mu());
        assertNull(limits.violation(e), () -> c.id() + ": " + limits.violation(e));
    }
}
