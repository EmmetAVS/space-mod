package spacemod.plan;

import java.util.Objects;
import spacemod.orbit.Vector3;

/**
 * What to search for in {@link TransferPlanner#rendezvous}.
 *
 * @param earliest first instant to leave at, µs
 * @param latest last instant to leave at, µs
 * @param parts how many equal parts {@code [earliest, latest]} is divided into, 1 to 1,000; each
 *     gets its own cheapest transfer
 * @param longestFlight longest time from departure to arrival, µs. It also limits the number of
 *     turns: going round more often is cheaper and slower
 * @param lowestDistance least distance from the body's centre allowed on the way, m
 * @param offset where to arrive relative to the target, m in the node axes of the target's state:
 *     x prograde, y normal, z radial. A craft should not be met at offset zero: that is a collision
 */
public record RendezvousRequest(long earliest, long latest, int parts, long longestFlight,
        double lowestDistance, Vector3 offset) {
    private static final int MOST_PARTS = 1_000;

    public RendezvousRequest {
        Objects.requireNonNull(offset, "offset");
        if (earliest >= latest) {
            throw new IllegalArgumentException("earliest must be before latest");
        }
        // The difference is positive; unsigned, it is right even where it does not fit a long.
        if (parts < 1 || parts > MOST_PARTS || Long.compareUnsigned(parts, latest - earliest) > 0) {
            throw new IllegalArgumentException("parts must be 1 to " + MOST_PARTS
                    + " and at most the range in µs: " + parts);
        }
        if (longestFlight <= 0) {
            throw new IllegalArgumentException("longestFlight must be > 0: " + longestFlight);
        }
        if (latest > Long.MAX_VALUE - longestFlight) {
            throw new IllegalArgumentException("latest + longestFlight does not fit a long");
        }
        if (!(lowestDistance >= 0 && lowestDistance < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(
                    "lowestDistance must be finite and >= 0: " + lowestDistance);
        }
        if (!offset.isFinite()) {
            throw new IllegalArgumentException("offset must be finite: " + offset);
        }
    }
}
