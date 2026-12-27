package spacemod.plan;

import java.util.Objects;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;

public record Craft(String body, Propulsion propulsion, FlightState state) {
    public Craft {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(propulsion, "propulsion");
        Objects.requireNonNull(state, "state");
    }
}
