package spacemod.orbit;

/**
 * The Stumpff functions c0…c3 of z, evaluated without cancellation (ExecPlan 001, D2).
 *
 * <p>c0(z) = cos√z, c1(z) = sin√z/√z, c2(z) = (1 − c0)/z, c3(z) = (1 − c1)/z for z &gt; 0, with
 * cosh and sinh of √−z for z &lt; 0. For |z| &lt; 1 a fixed-length Taylor series is used (its
 * truncation error is below 1e-20). Otherwise closed forms via {@link StrictMath} are used, with
 * c2 in the half-angle form ½·(sin(x/2)/(x/2))², which avoids computing 1 − cos x.
 *
 * <p>An instance is a small mutable holder so a propagation allocates nothing per evaluation. It
 * is not thread-safe; each call to {@link KeplerPropagator#propagate} uses its own.
 */
final class StumpffFunctions {

    /** Largest √−z for which cosh(√−z) cannot overflow. */
    static final double MAX_HYPERBOLIC_ARGUMENT = 700.0;

    // n!, multiplied up in double. The series coefficients are built from these constants and not
    // kept in a table, because an array's elements can be written (CORE-13 R4).
    private static final double F0 = 1.0;
    private static final double F1 = F0;
    private static final double F2 = F1 * 2;
    private static final double F3 = F2 * 3;
    private static final double F4 = F3 * 4;
    private static final double F5 = F4 * 5;
    private static final double F6 = F5 * 6;
    private static final double F7 = F6 * 7;
    private static final double F8 = F7 * 8;
    private static final double F9 = F8 * 9;
    private static final double F10 = F9 * 10;
    private static final double F11 = F10 * 11;
    private static final double F12 = F11 * 12;
    private static final double F13 = F12 * 13;
    private static final double F14 = F13 * 14;
    private static final double F15 = F14 * 15;
    private static final double F16 = F15 * 16;
    private static final double F17 = F16 * 17;
    private static final double F18 = F17 * 18;
    private static final double F19 = F18 * 19;
    private static final double F20 = F19 * 20;
    private static final double F21 = F20 * 21;
    private static final double F22 = F21 * 22;
    private static final double F23 = F22 * 23;
    private static final double F24 = F23 * 24;
    private static final double F25 = F24 * 25;

    double c0;
    double c1;
    double c2;
    double c3;

    /** Sets c0…c3 for z; all four become NaN if √−z exceeds {@link #MAX_HYPERBOLIC_ARGUMENT}. */
    void evaluate(double z) {
        evaluate(z, 0.0);
    }

    /**
     * Sets c0…c3 for the unevaluated sum z + zErr, where |zErr| is at most a few ulps of z.
     *
     * <p>For |z| ≥ 1 the closed forms are evaluated at s = √|z| and then corrected to first order
     * for the rounding of s and for zErr, using dc0/ds = ∓s·c1 and dc_k/ds = (c_{k−1} − k·c_k)/s.
     * Without this, the relative rounding error of s would be multiplied by s (up to hundreds)
     * in cosh and sinh, which far out on a hyperbola dominates the position error (ExecPlan 001,
     * Surprises).
     */
    void evaluate(double z, double zErr) {
        if (Math.abs(z) < 1.0) {
            // c0(z) = sum of (-z)^j / (2j)!
            c0 = series(z, 1.0 / F0, -1.0 / F2, 1.0 / F4, -1.0 / F6, 1.0 / F8, -1.0 / F10,
                    1.0 / F12, -1.0 / F14, 1.0 / F16, -1.0 / F18, 1.0 / F20, -1.0 / F22);
            // c1(z) = sum of (-z)^j / (2j + 1)!
            c1 = series(z, 1.0 / F1, -1.0 / F3, 1.0 / F5, -1.0 / F7, 1.0 / F9, -1.0 / F11,
                    1.0 / F13, -1.0 / F15, 1.0 / F17, -1.0 / F19, 1.0 / F21, -1.0 / F23);
            // c2(z) = sum of (-z)^j / (2j + 2)!
            c2 = series(z, 1.0 / F2, -1.0 / F4, 1.0 / F6, -1.0 / F8, 1.0 / F10, -1.0 / F12,
                    1.0 / F14, -1.0 / F16, 1.0 / F18, -1.0 / F20, 1.0 / F22, -1.0 / F24);
            // c3(z) = sum of (-z)^j / (2j + 3)!
            c3 = series(z, 1.0 / F3, -1.0 / F5, 1.0 / F7, -1.0 / F9, 1.0 / F11, -1.0 / F13,
                    1.0 / F15, -1.0 / F17, 1.0 / F19, -1.0 / F21, 1.0 / F23, -1.0 / F25);
            return;
        }
        double s;
        double ds;
        if (z > 0.0) {
            s = Math.sqrt(z);
            ds = (Math.fma(-s, s, z) + zErr) / (2.0 * s);
            double sin = StrictMath.sin(s);
            double h = StrictMath.sin(0.5 * s) / (0.5 * s);
            c0 = StrictMath.cos(s);
            c1 = sin / s;
            c2 = 0.5 * h * h;
            c3 = (s - sin) / (z * s);
        } else if (z >= -MAX_HYPERBOLIC_ARGUMENT * MAX_HYPERBOLIC_ARGUMENT) {
            s = Math.sqrt(-z);
            ds = (Math.fma(-s, s, -z) - zErr) / (2.0 * s);
            double sinh = StrictMath.sinh(s);
            double h = StrictMath.sinh(0.5 * s) / (0.5 * s);
            c0 = StrictMath.cosh(s);
            c1 = sinh / s;
            c2 = 0.5 * h * h;
            c3 = (sinh - s) / (-z * s);
        } else {
            c0 = c1 = c2 = c3 = Double.NaN;
            return;
        }
        double k = ds / s;
        double d0 = (z > 0.0 ? -s : s) * c1 * ds;
        double d1 = (c0 - c1) * k;
        double d2 = (c1 - 2.0 * c2) * k;
        double d3 = (c2 - 3.0 * c3) * k;
        c0 += d0;
        c1 += d1;
        c2 += d2;
        c3 += d3;
    }

    /** Horner's rule for a0 + a1·z + … + a11·z^11. */
    private static double series(double z, double a0, double a1, double a2, double a3, double a4,
            double a5, double a6, double a7, double a8, double a9, double a10, double a11) {
        double sum = Math.fma(a11, z, a10);
        sum = Math.fma(sum, z, a9);
        sum = Math.fma(sum, z, a8);
        sum = Math.fma(sum, z, a7);
        sum = Math.fma(sum, z, a6);
        sum = Math.fma(sum, z, a5);
        sum = Math.fma(sum, z, a4);
        sum = Math.fma(sum, z, a3);
        sum = Math.fma(sum, z, a2);
        sum = Math.fma(sum, z, a1);
        sum = Math.fma(sum, z, a0);
        return sum;
    }
}
