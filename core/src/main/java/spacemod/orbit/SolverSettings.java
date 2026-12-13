package spacemod.orbit;

/**
 * Numerical control parameters of {@link KeplerPropagator}.
 *
 * @param maxIterations maximum number of solver steps (Laguerre–Conway or bisection) before the
 *     propagation fails with {@link FailureReason#SOLVER_NOT_CONVERGED}; at least 1
 * @param relativeTolerance the solver stops when its correction |Δχ| is at most this fraction of
 *     |χ|; in (0, 1)
 * @param minimumDistanceFraction a span that brings the object closer to the centre than this
 *     fraction of its initial distance fails with {@link FailureReason#UNSUPPORTED_MIN_DISTANCE};
 *     in [0, 1)
 */
public record SolverSettings(int maxIterations, double relativeTolerance,
        double minimumDistanceFraction) {

    /** 64 iterations, a tolerance of 4 unit roundoffs (4·2⁻⁵³) and a fraction of 1e-6. */
    public static final SolverSettings DEFAULT = new SolverSettings(64, 0x1p-51, 1e-6);

    public SolverSettings {
        if (maxIterations < 1) {
            throw new IllegalArgumentException("maxIterations must be >= 1");
        }
        if (!(relativeTolerance > 0.0 && relativeTolerance < 1.0)) {
            throw new IllegalArgumentException("relativeTolerance must be in (0, 1)");
        }
        if (!(minimumDistanceFraction >= 0.0 && minimumDistanceFraction < 1.0)) {
            throw new IllegalArgumentException("minimumDistanceFraction must be in [0, 1)");
        }
    }
}
