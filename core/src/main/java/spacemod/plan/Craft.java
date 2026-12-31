package spacemod.plan;

import java.util.Objects;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;

/**
 * What plans are made for: a central body, an engine with its dry mass, and a state with
 * propellant. The craft coasts from that state unless a plan burns.
 *
 * @param body catalog id of the central body
 * @param propulsion engine and dry mass
 * @param state the craft at one instant, in the body's inertial frame
 */
public record Craft(String body, Propulsion propulsion, FlightState state) {
    public Craft {
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(propulsion, "propulsion");
        Objects.requireNonNull(state, "state");
    }
}
