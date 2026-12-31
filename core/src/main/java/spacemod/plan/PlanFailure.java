package spacemod.plan;

/** Why a list of nodes cannot be planned. The order is the order in which the first three apply. */
public enum PlanFailure {
    /** The intended path has no state at the node, or no node axes there. */
    NO_STATE,
    /** The rocket equation needs more propellant than is left before the burn. */
    INSUFFICIENT_PROPELLANT,
    /** The burn would have to start before the craft's state or the previous burn's end. */
    NO_TIME,
    /** No burn was found that meets the accuracy limits, a burn that is too long included. */
    NO_BURN_FOUND
}
