package spacemod.instruments;

import java.util.List;
import java.util.Optional;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;

/** Evaluates the display copy of a craft's orbit without moving its anchor. */
public final class NavigationPanel {
    public static List<String> lines(Optional<CoastingOrbit> orbit, String craftId, long t, Optional<Fuel> fuel) {
        if (orbit.isEmpty()) {
            return NavigationLines.notOrbiting(craftId);
        }
        CoastingOrbit coasting = orbit.get();
        if (coasting.stateAt(t) instanceof CoastingOrbit.At at) {
            return NavigationLines.values(craftId, NavigationReadout.of(Bodies.CATALOG, at.state()), fuel);
        }
        return NavigationLines.unavailable(craftId, coasting.anchor().body());
    }

    private NavigationPanel() {}
}
