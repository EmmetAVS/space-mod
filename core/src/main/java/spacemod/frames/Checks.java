package spacemod.frames;

import java.math.BigDecimal;
import java.util.Objects;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Argument and result checks shared by the frame types. */
final class Checks {

    private Checks() {}

    static void finite(Vector3 v, String name) {
        Objects.requireNonNull(v, name);
        if (!v.isFinite()) {
            throw new IllegalArgumentException(name + " is not finite: " + v);
        }
    }

    static void finite(double x, String name) {
        if (!Double.isFinite(x)) {
            throw new IllegalArgumentException(name + " is not finite: " + x);
        }
    }

    static Vector3 result(Vector3 v) {
        if (!v.isFinite()) {
            throw new ArithmeticException("result is not finite: " + v);
        }
        return v;
    }

    static AstroState astro(String body, long t, Vector3 position, Vector3 velocity) {
        return new AstroState(body, t, new StateVector(result(position), result(velocity)));
    }

    static void sameBodyAndTime(AstroState expected, AstroState actual, String what) {
        if (!expected.body().equals(actual.body()) || expected.t() != actual.t()) {
            throw new IllegalArgumentException(what + " is about " + actual.body() + " at t = "
                    + actual.t() + ", not " + expected.body() + " at t = " + expected.t());
        }
    }

    private static final double TOLERANCE = 1e-6;
    private static final BigDecimal EXACT_TOLERANCE = new BigDecimal("0.000001");

    /** Whether the Euclidean norm of the finite components is within 1e-6 of 1. */
    static boolean nearlyUnit(double... c) {
        double squares = 0;
        for (double x : c) {
            squares = Math.fma(x, x, squares);
        }
        double deviation = Math.abs(Math.sqrt(squares) - 1);
        if (Math.abs(deviation - TOLERANCE) > 1e-12) {
            return deviation < TOLERANCE;
        }
        // Too close to the limit for doubles to decide: compare the squares exactly.
        BigDecimal exact = BigDecimal.ZERO;
        for (double x : c) {
            exact = exact.add(new BigDecimal(x).pow(2));
        }
        return exact.compareTo(BigDecimal.ONE.subtract(EXACT_TOLERANCE).pow(2)) >= 0
                && exact.compareTo(BigDecimal.ONE.add(EXACT_TOLERANCE).pow(2)) <= 0;
    }

    /** Whether {@code |a · b| <= 1e-6}, for nearly unit vectors. */
    static boolean nearlyPerpendicular(Vector3 a, Vector3 b) {
        double dot = Math.abs(a.dot(b));
        if (Math.abs(dot - TOLERANCE) > 1e-12) {
            return dot < TOLERANCE;
        }
        BigDecimal exact = new BigDecimal(a.x()).multiply(new BigDecimal(b.x()))
                .add(new BigDecimal(a.y()).multiply(new BigDecimal(b.y())))
                .add(new BigDecimal(a.z()).multiply(new BigDecimal(b.z())));
        return exact.abs().compareTo(EXACT_TOLERANCE) <= 0;
    }
}
