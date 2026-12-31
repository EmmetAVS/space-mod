package spacemod.plan;

import java.util.List;
import java.util.Objects;

/**
 * A departure, a coast and an arrival, with a node at each end. Both nodes go straight into
 * {@link ManoeuvrePlanner#plan}.
 *
 * @param body catalog id of the central body
 * @param departure instant of the first node, µs
 * @param arrival instant of the second node, µs
 * @param revolutions whole turns the coast makes before its last part
 * @param nodes the departure and arrival nodes; copied
 * @param totalDeltaV the sum of the magnitudes of the nodes, m/s
 */
public record Transfer(String body, long departure, long arrival, int revolutions,
        List<ManoeuvreNode> nodes, double totalDeltaV) {
    public Transfer {
        Objects.requireNonNull(body, "body");
        nodes = List.copyOf(nodes);
    }
}
