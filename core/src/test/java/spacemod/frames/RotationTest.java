package spacemod.frames;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import spacemod.orbit.Vector3;

class RotationTest {

    private static final double H = Math.sqrt(0.5);
    private static final Vector3 X = new Vector3(1, 0, 0);
    private static final Vector3 Y = new Vector3(0, 1, 0);
    private static final Vector3 Z = new Vector3(0, 0, 1);
    private static final Rotation ABOUT_X = new Rotation(H, H, 0, 0);
    private static final Rotation ABOUT_Z = new Rotation(H, 0, 0, H);

    private static void assertVector(Vector3 expected, Vector3 actual) {
        assertEquals(0, expected.minus(actual).norm(), 1e-15, () -> actual.toString());
    }

    @Test
    void quarterTurnsPinHandedness() {
        assertVector(Y, ABOUT_Z.apply(X));
        assertVector(Z, ABOUT_X.apply(Y));
        assertVector(X, ABOUT_Z.inverse().apply(Y));
    }

    @Test
    void afterAppliesItsArgumentFirst() {
        assertVector(Z, ABOUT_X.after(ABOUT_Z).apply(X));
        assertVector(Y, ABOUT_Z.after(ABOUT_X).apply(X));
    }

    @Test
    void advancedTurnsAboutTheOuterAxes() {
        Vector3 omega = new Vector3(0, 0, Math.PI / 2);
        assertVector(Y, Rotation.IDENTITY.advanced(omega, 0, 1_000_000).apply(X));
        assertVector(Y.scale(-1), Rotation.IDENTITY.advanced(omega, 0, -1_000_000).apply(X));
        assertVector(ABOUT_Z.after(ABOUT_X).apply(Y),
                ABOUT_X.advanced(omega, 5, 1_000_005).apply(Y));
        assertEquals(ABOUT_X, ABOUT_X.advanced(Vector3.ZERO, 0, 99));
    }

    @Test
    void advancedAtExtremeMagnitudes() {
        assertVector(Y, Rotation.IDENTITY
                .advanced(new Vector3(0, 0, 1e300), 0, 0).after(ABOUT_Z).apply(X));
        assertVector(X, Rotation.IDENTITY
                .advanced(new Vector3(0, 0, Double.MIN_VALUE), 0, 1).apply(X));
        assertThrows(ArithmeticException.class, () -> Rotation.IDENTITY
                .advanced(new Vector3(0, 0, Double.MAX_VALUE), 0, Long.MAX_VALUE));
        assertThrows(ArithmeticException.class, () -> Rotation.IDENTITY
                .advanced(Vector3.ZERO, -1, Long.MAX_VALUE));
    }

    @Test
    void constructorNormalisesWithinTolerance() {
        Rotation r = new Rotation(1 + 0.9e-6, 0, 0, 0);
        assertEquals(1.0, r.w());
        new Rotation(1 - 0.9e-6, 0, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> new Rotation(1 + 1.1e-6, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Rotation(1 - 1.1e-6, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Rotation(0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Rotation(Double.NaN, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new Rotation(1, 0, 0, Double.POSITIVE_INFINITY));
    }

    @Test
    void argumentAndResultChecks() {
        assertThrows(NullPointerException.class, () -> ABOUT_X.apply(null));
        assertThrows(NullPointerException.class, () -> ABOUT_X.after(null));
        assertThrows(NullPointerException.class, () -> ABOUT_X.advanced(null, 0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> ABOUT_X.apply(new Vector3(Double.NaN, 0, 0)));
        assertThrows(ArithmeticException.class, () -> new Rotation(0.5, 0.5, 0.5, 0.5)
                .apply(new Vector3(Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE)));
    }

    @Test
    void nativeAxes() {
        assertEquals(new Vector3(1, 3, -2), NativeAxes.toNative(new Vector3(1, 2, 3)));
        assertEquals(new Vector3(1, -3, 2), NativeAxes.toAstro(new Vector3(1, 2, 3)));
        Vector3 v = new Vector3(0.3, -0.7, 1.9);
        Rotation q = new Rotation(0.5, 0.5, -0.5, 0.5);
        assertVector(NativeAxes.toNative(q.apply(v)), NativeAxes.toNative(q).apply(v));
        assertVector(NativeAxes.toAstro(q.apply(v)), NativeAxes.toAstro(q).apply(v));
        assertThrows(NullPointerException.class, () -> NativeAxes.toNative((Rotation) null));
        assertThrows(IllegalArgumentException.class,
                () -> NativeAxes.toAstro(new Vector3(0, Double.NaN, 0)));
    }
}
