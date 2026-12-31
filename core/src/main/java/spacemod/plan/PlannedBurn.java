package spacemod.plan;

import java.util.Objects;
import spacemod.flight.Burn;
import spacemod.frames.AstroState;

/**
 * The engine burn that carries out one node, and what it leads to.
 *
 * @param node the node
 * @param burn the burn
 * @param intended where the path of instantaneous manoeuvres is at the burn's end
 * @param predicted where the craft is at the burn's end, as the plan's trajectory has it
 * @param propellantUsed propellant the burn uses, kg
 * @param propellantLeft propellant left after it, kg
 */
public record PlannedBurn(ManoeuvreNode node, Burn burn, AstroState intended, AstroState predicted,
        double propellantUsed, double propellantLeft) {
    public PlannedBurn {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(burn, "burn");
        Objects.requireNonNull(intended, "intended");
        Objects.requireNonNull(predicted, "predicted");
    }
}
