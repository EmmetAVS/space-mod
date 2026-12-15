package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Chained 1/20 s steps (D13): each output feeds the next call. At 1 s, 1 min, 1 h and 1 day the
 * chained state is compared with a single call over the same total time and with the reference
 * (chained.csv); both must meet the D7/D16 limits of a single call of that duration. The growth
 * table is printed.
 */
class ChainedStepTest {

    static final double STEP = 0.05;

    @ParameterizedTest
    @ValueSource(strings = {"circular", "elliptic", "hyperbolic"})
    void chainedStepsStayWithinLimits(String orbit) {
        Map<Long, ReferenceFixtures.Case> checkpoints = new TreeMap<>();
        for (ReferenceFixtures.Case c : ReferenceFixtures.load("chained.csv")) {
            if (c.id().startsWith(orbit + "_")) {
                checkpoints.put(Long.parseLong(c.note().substring("steps=".length())), c);
            }
        }
        List<String> problems = new ArrayList<>();
        KeplerPropagator p = new KeplerPropagator();
        ReferenceFixtures.Case first = checkpoints.values().iterator().next();
        StateVector state = first.initial();
        long done = 0;
        System.out.printf("%-10s %9s %16s %16s%n", orbit, "steps", "vs single (m)",
                "vs reference (m)");
        for (Map.Entry<Long, ReferenceFixtures.Case> cp : checkpoints.entrySet()) {
            for (; done < cp.getKey(); done++) {
                state = ((PropagationResult.Success) p.propagate(state, first.mu(), STEP)).state();
            }
            ReferenceFixtures.Case c = cp.getValue();
            PropagationResult.Success single = assertInstanceOf(PropagationResult.Success.class,
                    p.propagate(c.initial(), c.mu(), c.dt()));
            double vsSingle = state.position().minus(single.state().position()).norm();
            AccuracyLimits.Errors e = AccuracyLimits.errors(c.initial(), state, c.expected(),
                    c.mu());
            System.out.printf("%-10s %9d %16.3e %16.3e%n", "", done, vsSingle, e.position());
            String v = c.limits().violation(e);
            if (v != null) {
                problems.add(c.id() + ": " + v);
            }
        }
        assertNull(problems.isEmpty() ? null : problems.toString());
    }
}
