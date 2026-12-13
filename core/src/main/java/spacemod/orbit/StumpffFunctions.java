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

    private static final int TERMS = 12;
    /** SERIES[k][j] = (−1)^j / (2j + k)!. */
    private static final double[][] SERIES = new double[4][TERMS];

    static {
        for (int k = 0; k < 4; k++) {
            for (int j = 0; j < TERMS; j++) {
                double factorial = 1.0;
                for (int i = 2; i <= 2 * j + k; i++) {
                    factorial *= i;
                }
                SERIES[k][j] = ((j & 1) == 0 ? 1.0 : -1.0) / factorial;
            }
        }
    }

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
            c0 = series(SERIES[0], z);
            c1 = series(SERIES[1], z);
            c2 = series(SERIES[2], z);
            c3 = series(SERIES[3], z);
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

    private static double series(double[] coefficients, double z) {
        double sum = coefficients[TERMS - 1];
        for (int j = TERMS - 2; j >= 0; j--) {
            sum = Math.fma(sum, z, coefficients[j]);
        }
        return sum;
    }
}
