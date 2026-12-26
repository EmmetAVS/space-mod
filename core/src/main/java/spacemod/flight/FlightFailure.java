package spacemod.flight;

/** Why a {@link FlightPath} returned no state. */
public enum FlightFailure {
    /** The state of a coast could not be computed; the message names the reason. */
    COAST_FAILED,
    /** The evaluation would take more work than the implementation is willing to spend. */
    WORK_LIMIT,
    /** A value could not be represented or computed. */
    NUMERICAL_FAILURE
}
