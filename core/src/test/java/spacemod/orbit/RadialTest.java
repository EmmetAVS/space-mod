package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Purely radial initial states (r × v = 0, including zero velocity) are unsupported. */
class RadialTest {

    static Stream<StateVector> radialStates() {
        return Stream.of(
                new StateVector(new Vector3(7e6, 0, 0), new Vector3(100, 0, 0)),
                new StateVector(new Vector3(7e6, 0, 0), new Vector3(-100, 0, 0)),
                new StateVector(new Vector3(7e6, 0, 0), Vector3.ZERO),
                new StateVector(new Vector3(1e6, 2e6, 3e6), new Vector3(10, 20, 30)),
                new StateVector(new Vector3(1e6, 2e6, 3e6), new Vector3(-10, -20, -30)));
    }

    @ParameterizedTest
    @MethodSource("radialStates")
    void radialStartIsUnsupported(StateVector s) {
        PropagationResult.Failure f = assertInstanceOf(PropagationResult.Failure.class,
                new KeplerPropagator().propagate(s, 3.986004418e14, 60));
        assertEquals(FailureReason.UNSUPPORTED_RADIAL, f.reason());
    }
}
