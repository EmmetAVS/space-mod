package spacemod.trajectory;

import java.util.Objects;

/**
 * A span {@code [start, end)} of a trajectory over which one provider computes states about one
 * central body. {@code end} is {@code Long.MAX_VALUE} while no later change is known.
 *
 * @param start first instant, µs
 * @param end first instant after the segment, µs
 * @param body catalog id of the central body
 * @param mu gravitational parameter of that body, m³/s²; 0 for no gravity
 * @param model name of the model that computes the states
 * @param warpEligible whether time warp may skip over this segment (CORE-04 §6)
 * @param cause why the segment begins
 */
public record Segment(long start, long end, String body, double mu, String model,
        boolean warpEligible, Cause cause) {

    /**
     * Why a segment begins. The first segment of a trajectory has cause {@code ANCHOR}.
     * {@code REANCHOR} is deprecated: it marked the 30-day hops of a coast, which CORE-14 removed,
     * and no provider uses it. It stays so that existing code compiles, and without the annotation
     * because some of that code treats warnings as errors.
     */
    public enum Cause { ANCHOR, REANCHOR, BURN_START, BURN_END, PROPELLANT_EXHAUSTED, MODEL_CHANGE }

    public Segment {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(cause, "cause");
        if (start >= end) {
            throw new IllegalArgumentException("segment is empty: [" + start + ", " + end + ")");
        }
        if (!(mu >= 0.0 && mu < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("mu must be finite and >= 0: " + mu);
        }
    }
}
