package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Zero duration returns the initial state itself, preserving the sign of the zero. */
class ZeroDurationTest {

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -0.0})
    void zeroDurationReturnsInitialState(double zero) {
        StateVector s = new StateVector(new Vector3(7e6, 1e5, -2e5), new Vector3(10, 7500, 30));
        PropagationResult.Success ok = assertInstanceOf(PropagationResult.Success.class,
                new KeplerPropagator().propagate(s, 3.986004418e14, zero));
        assertSame(s, ok.state());
        assertEquals(Double.doubleToRawLongBits(zero), Double.doubleToRawLongBits(ok.elapsedTime()));
        assertEquals(0, ok.diagnostics().iterations());
        assertEquals(ok.diagnostics().initial(), ok.diagnostics().finalInvariants());
        assertEquals(0.0, ok.diagnostics().energyDrift());
        assertEquals(0.0, ok.diagnostics().angularMomentumDrift());
    }
}
