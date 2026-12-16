package spacemod.flight;

/** Why a {@link FlightPath} returned no state. */
public enum FlightFailure {
    /** A coast could not be propagated by {@link spacemod.orbit.KeplerPropagator}. */
    COAST_FAILED,
    /** The evaluation would take more work than the implementation is willing to spend. */
    WORK_LIMIT,
    /** A value could not be represented or computed. */
    NUMERICAL_FAILURE
}
