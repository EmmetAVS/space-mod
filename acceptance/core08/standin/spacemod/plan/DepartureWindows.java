package spacemod.plan;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record DepartureWindows(String body, List<Part> parts) {
    public record Part(long from, long to, Optional<Transfer> cheapest) {
        public Part {
            Objects.requireNonNull(cheapest, "cheapest");
        }
    }

    public DepartureWindows {
        Objects.requireNonNull(body, "body");
        parts = List.copyOf(parts);
    }

    public Optional<Transfer> best() {
        Transfer best = null;
        for (Part p : parts) {
            Transfer t = p.cheapest().orElse(null);
            if (t != null && (best == null || t.totalDeltaV() < best.totalDeltaV())) {
                best = t;
            }
        }
        return Optional.ofNullable(best);
    }
}
