package spacemod.plan;

import java.util.Objects;
import spacemod.orbit.Vector3;

public record RendezvousRequest(long earliest, long latest, int parts, long longestFlight,
        double lowestDistance, Vector3 offset) {
    public RendezvousRequest {
        Objects.requireNonNull(offset, "offset");
        if (!offset.isFinite() || earliest >= latest || parts < 1 || parts > 1000 || longestFlight <= 0
            || !(lowestDistance >= 0 && lowestDistance < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("request");
        }
        long span = latest - earliest;
        if (span > 0 && parts > span) {
            throw new IllegalArgumentException("parts");
        }
        if (latest > Long.MAX_VALUE - longestFlight) {
            throw new IllegalArgumentException("latest + longestFlight");
        }
    }
}
