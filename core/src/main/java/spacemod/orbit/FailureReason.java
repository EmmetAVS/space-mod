package spacemod.orbit;

/** Why a propagation returned no state. */
public enum FailureReason {
    /** A non-finite value, μ ≤ 0, a zero initial position, or magnitudes that overflow. */
    INVALID_INPUT,
    /** The initial state is purely radial (r × v = 0, including zero velocity). */
    UNSUPPORTED_RADIAL,
    /** The requested span, endpoints included, comes closer to the centre than the minimum. */
    UNSUPPORTED_MIN_DISTANCE,
    /** The Kepler solver did not converge within the iteration limit. */
    SOLVER_NOT_CONVERGED,
    /** Overflow or a failed self-check made the result untrustworthy. */
    NUMERICAL_FAILURE
}
