package spacemod.trajectory;
public record Segment(long start, long end, String body, double mu, String model, boolean warpEligible, Cause cause) {
    public enum Cause { ANCHOR, REANCHOR, BURN_START, BURN_END, PROPELLANT_EXHAUSTED, MODEL_CHANGE }
}
