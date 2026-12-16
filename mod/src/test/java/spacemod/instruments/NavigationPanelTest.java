package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

class NavigationPanelTest {
    private static final String ID = "1234abcd";

    @Test
    void evaluatesTheOrbitWithoutChangingItsAnchor() {
        AstroState anchor = new AstroState(BodyCatalog.EARTH, 0,
                Placement.circular(Bodies.CATALOG.body(BodyCatalog.EARTH), 400_000, 0));
        CoastingOrbit orbit = new CoastingOrbit(anchor, Bodies.CATALOG);
        List<String> lines = NavigationPanel.lines(Optional.of(orbit), ID, 50_000, Optional.empty());
        assertTrue(lines.get(8).endsWith("0.4 km"), lines.toString());
        assertEquals(anchor, orbit.anchor());
    }

    @Test
    void distinguishesAbsentOrbitAndUncomputableState() {
        assertEquals(List.of("NAV " + ID, "NOT IN ORBIT"),
                NavigationPanel.lines(Optional.empty(), ID, 50_000, Optional.empty()));
        CoastingOrbit radial = new CoastingOrbit(new AstroState(BodyCatalog.EARTH, 0,
                new StateVector(new Vector3(7_000_000, 0, 0), Vector3.ZERO)), Bodies.CATALOG);
        assertEquals(List.of("NAV " + ID + "  Earth", "NO ORBIT STATE"),
                NavigationPanel.lines(Optional.of(radial), ID, 50_000, Optional.empty()));
    }
}
