package spacemod.plan;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What leaving costs over time: the cheapest transfer in each equal part of a range of departures.
 * A window is a run of parts whose cheapest transfer is cheap.
 *
 * @param body catalog id of the central body
 * @param parts in order of time; copied
 */
public record DepartureWindows(String body, List<Part> parts) {

    /**
     * @param from first instant of the part, µs
     * @param to last instant of the part, µs: the next part starts there
     * @param cheapest the cheapest transfer found that departs in {@code [from, to]}
     */
    public record Part(long from, long to, Optional<Transfer> cheapest) {
        public Part {
            Objects.requireNonNull(cheapest, "cheapest");
        }
    }

    public DepartureWindows {
        Objects.requireNonNull(body, "body");
        parts = List.copyOf(parts);
    }

    /** The cheapest transfer of all parts, the earliest if equal; empty if there is none. */
    public Optional<Transfer> best() {
        Transfer best = null;
        for (Part part : parts) {
            Transfer t = part.cheapest().orElse(null);
            if (t != null && (best == null || t.totalDeltaV() < best.totalDeltaV())) {
                best = t;
            }
        }
        return Optional.ofNullable(best);
    }
}
