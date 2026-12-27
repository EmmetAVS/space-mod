package spacemod.plan;

import java.util.Objects;
import spacemod.flight.Burn;
import spacemod.frames.AstroState;

public record PlannedBurn(ManoeuvreNode node, Burn burn, AstroState intended, AstroState predicted,
        double propellantUsed, double propellantLeft) {
    public PlannedBurn {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(burn, "burn");
        Objects.requireNonNull(intended, "intended");
        Objects.requireNonNull(predicted, "predicted");
    }
}
