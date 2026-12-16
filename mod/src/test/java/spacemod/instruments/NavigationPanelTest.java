package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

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
        NavigationPanel.Readings panel = assertInstanceOf(NavigationPanel.Readings.class,
                NavigationPanel.at(Optional.of(orbit), ID, 50_000, Optional.empty()));
        assertEquals("0.4", panel.values().y());
        assertEquals(anchor, orbit.anchor());
    }

    @Test
    void distinguishesAbsentOrbitAndUncomputableState() {
        assertEquals(new NavigationPanel.Status(ID, "Navigation", "Not in orbit"),
                NavigationPanel.at(Optional.empty(), ID, 50_000, Optional.empty()));
        CoastingOrbit radial = new CoastingOrbit(new AstroState(BodyCatalog.EARTH, 0,
                new StateVector(new Vector3(7_000_000, 0, 0), Vector3.ZERO)), Bodies.CATALOG);
        assertEquals(new NavigationPanel.Status(ID, "Earth navigation", "No orbit state"),
                NavigationPanel.at(Optional.of(radial), ID, 50_000, Optional.empty()));
    }
}
