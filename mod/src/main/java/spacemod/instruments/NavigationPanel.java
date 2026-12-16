package spacemod.instruments;

import java.util.Optional;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;

/** The panel at one display instant, evaluated without moving the orbit's anchor. */
public sealed interface NavigationPanel {
    String craftId();
    String title();

    record Readings(String craftId, String title, NavigationText values) implements NavigationPanel {}
    record Status(String craftId, String title, String message) implements NavigationPanel {}

    static NavigationPanel at(Optional<CoastingOrbit> orbit, String craftId, long t, Optional<Fuel> fuel) {
        if (orbit.isEmpty()) {
            return new Status(craftId, "Navigation", "Not in orbit");
        }
        CoastingOrbit coasting = orbit.get();
        String body = NavigationText.bodyName(coasting.anchor().body());
        if (coasting.stateAt(t) instanceof CoastingOrbit.At at) {
            return new Readings(craftId, body + " orbit",
                    NavigationText.of(NavigationReadout.of(Bodies.CATALOG, at.state()), fuel));
        }
        return new Status(craftId, body + " navigation", "No orbit state");
    }
}
