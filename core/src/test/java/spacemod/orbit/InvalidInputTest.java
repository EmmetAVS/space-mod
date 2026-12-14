package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Non-finite values, μ ≤ 0 and a zero position fail with INVALID_INPUT. Finite magnitudes never do
 * (decision P5); see {@link ContractTest}.
 */
class InvalidInputTest {

    private static final double MU = 3.986004418e14;
    private static final double[] GOOD = {7e6, 0, 0, 0, 7546, 0};

    record Input(String name, double mu, double[] s, double dt, String messagePart) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Input> inputs() {
        List<Input> in = new ArrayList<>();
        String[] names = {"position.x", "position.y", "position.z", "velocity.x", "velocity.y",
            "velocity.z"};
        for (double bad : new double[] {Double.NaN, Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY}) {
            for (int i = 0; i < 6; i++) {
                double[] s = GOOD.clone();
                s[i] = bad;
                in.add(new Input(names[i] + "=" + bad, MU, s, 60, names[i]));
            }
            in.add(new Input("duration=" + bad, MU, GOOD, bad, "duration"));
            in.add(new Input("mu=" + bad, bad, GOOD, 60, "mu"));
        }
        in.add(new Input("mu=0", 0.0, GOOD, 60, "mu"));
        in.add(new Input("mu=-0", -0.0, GOOD, 60, "mu"));
        in.add(new Input("mu<0", -MU, GOOD, 60, "mu"));
        in.add(new Input("zero position", MU, new double[] {0, 0, 0, 0, 7546, 0}, 60,
                "position"));
        return in.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("inputs")
    void failsWithInvalidInput(Input i) {
        StateVector s = new StateVector(new Vector3(i.s[0], i.s[1], i.s[2]),
                new Vector3(i.s[3], i.s[4], i.s[5]));
        PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                new KeplerPropagator().propagate(s, i.mu, i.dt));
        assertEquals(FailureReason.INVALID_INPUT, f.reason());
        assertTrue(f.message().contains(i.messagePart), f.message());
        assertNull(f.diagnostics().conic());
        assertNull(f.diagnostics().finalInvariants());
    }
}
