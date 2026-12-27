package spacemod.plan;

import java.util.List;
import java.util.Objects;

public record Transfer(String body, long departure, long arrival, int revolutions,
        List<ManoeuvreNode> nodes, double totalDeltaV) {
    public Transfer {
        Objects.requireNonNull(body, "body");
        nodes = List.copyOf(nodes);
    }
}
