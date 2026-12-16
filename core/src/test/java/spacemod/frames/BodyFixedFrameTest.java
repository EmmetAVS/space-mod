package spacemod.frames;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class BodyFixedFrameTest {

    private static final Vector3 X = new Vector3(1, 0, 0);
    private static final Vector3 Z = new Vector3(0, 0, 1);
    private static final double RATE = 7.2921150e-5;
    private static final BodyFixedFrame FRAME =
            new BodyFixedFrame("e", Z, X, RATE, Math.PI / 2);

    @Test
    void workedExample() {
        FixedState fixed = FRAME.toFixed(new AstroState("e", 0, new StateVector(
                new Vector3(7_000_000, 0, 0), new Vector3(0, 7546.053290107542, 0))));
        assertEquals(0, fixed.position().minus(new Vector3(0, -7_000_000, 0)).norm(), 1e-6);
        assertEquals(0, fixed.velocity().minus(new Vector3(7035.605240107542, 0, 0)).norm(), 1e-9);
    }

    @Test
    void pointAtRestOnTheBodyMovesWithIt() {
        AstroState state = FRAME.toInertial(
                new FixedState(new Vector3(6.4e6, 0, 0), Vector3.ZERO), 0);
        assertEquals("e", state.body());
        assertEquals(0, state.state().position().minus(new Vector3(0, 6.4e6, 0)).norm(), 1e-6);
        assertEquals(0, state.state().velocity().minus(new Vector3(-RATE * 6.4e6, 0, 0)).norm(),
                1e-9);
    }

    @Test
    void zeroAndRetrogradeRates() {
        FixedState point = new FixedState(new Vector3(1, 0, 0), Vector3.ZERO);
        assertEquals(0, new BodyFixedFrame("e", Z, X, 0, 0).toInertial(point, 999_999_999)
                .state().position().minus(X).norm(), 1e-15);
        assertEquals(0, new BodyFixedFrame("e", Z, X, -Math.PI / 2, 0).toInertial(point, 1_000_000)
                .state().position().minus(new Vector3(0, -1, 0)).norm(), 1e-15);
    }

    @Test
    void axesAreTheSameBasisUsedByTheFrameTransform() {
        double tilt = 0.4;
        BodyFixedFrame tilted = new BodyFixedFrame("e", new Vector3(0, Math.sin(tilt),
                Math.cos(tilt)), X, RATE, 0.8);
        long t = -1_234_567;
        BodyAxes basis = tilted.axes(t);
        assertEquals(basis.primeMeridian(),
                tilted.toInertial(new FixedState(X, Vector3.ZERO), t).state().position());
        assertEquals(basis.east(),
                tilted.toInertial(new FixedState(new Vector3(0, 1, 0), Vector3.ZERO), t)
                        .state().position());
        assertEquals(basis.pole(),
                tilted.toInertial(new FixedState(Z, Vector3.ZERO), t).state().position());
    }

    @Test
    void constructorRejections() {
        assertThrows(IllegalArgumentException.class,
                () -> new BodyFixedFrame("e", Z.scale(1 + 2e-6), X, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BodyFixedFrame("e", Z, X.scale(1 - 2e-6), 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BodyFixedFrame("e", Z, new Vector3(1, 0, 2e-6), 0, 0));
        new BodyFixedFrame("e", Z, new Vector3(1, 0, 0.5e-6), 0, 0);
        assertThrows(IllegalArgumentException.class,
                () -> new BodyFixedFrame("e", Z, X, Double.NaN, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BodyFixedFrame("e", Z, X, 0, Double.POSITIVE_INFINITY));
        assertThrows(NullPointerException.class, () -> new BodyFixedFrame(null, Z, X, 0, 0));
        assertThrows(NullPointerException.class, () -> new BodyFixedFrame("e", null, X, 0, 0));
        assertThrows(NullPointerException.class, () -> new BodyFixedFrame("e", Z, null, 0, 0));
    }

    @Test
    void mismatchNullAndNonFiniteResult() {
        assertThrows(IllegalArgumentException.class, () -> FRAME.toFixed(
                new AstroState("other", 0, new StateVector(X, X))));
        assertThrows(NullPointerException.class, () -> FRAME.toFixed(null));
        assertThrows(NullPointerException.class, () -> FRAME.toInertial(null, 0));
        assertThrows(ArithmeticException.class, () -> new BodyFixedFrame("e", Z, X, 1e300, 0)
                .toInertial(new FixedState(X, X), Long.MAX_VALUE));
        assertThrows(ArithmeticException.class,
                () -> new BodyFixedFrame("e", Z, X, 1e300, 0).axes(Long.MAX_VALUE));
    }
}
