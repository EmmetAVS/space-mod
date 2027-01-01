package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import spacemod.instruments.OrbitPanelText.Engine;
import spacemod.instruments.OrbitPanelText.Row;

class PanelTextTest {
    private static final NavigationPanel PANEL = new NavigationPanel.Readings("1234abcd", "Earth orbit",
            new NavigationText("400.0 km", "7,672.6 m/s", "401.0 km", "399.0 km", "1h 32m 25s",
                    "200 / 200 kg (100%)", "1", "2", "3"));
    private static final Optional<Fuel> FUEL = Optional.of(new Fuel(200, 200, false));

    @Test
    void sizesStepRound() {
        assertEquals(PanelSize.MINIMISED, PanelSize.COMPACT.next());
        assertEquals(PanelSize.FULL, PanelSize.MINIMISED.next());
        assertEquals(PanelSize.COMPACT, PanelSize.FULL.next());
    }

    @Test
    void compact() {
        List<Row> rows = OrbitPanelText.compact(PANEL, FUEL, Optional.of(new Engine(0, false, false, 200)));
        assertEquals(List.of(new Row("Alt", "400.0 km"), new Row("Speed", "7,672.6 m/s"), new Row("Ap", "401.0 km"),
                new Row("Pe", "399.0 km"), new Row("Period", "1h 32m 25s"), new Row("Fuel", "200 kg"),
                new Row("Throttle", "0% · Off")), rows);
        rows = OrbitPanelText.compact(PANEL, Optional.of(new Fuel(5, 200, true)), Optional.empty());
        assertEquals(new Row("Fuel", "infinite"), rows.getLast());
        assertEquals(6, rows.size());
        var status = new NavigationPanel.Status("1234abcd", "Navigation", "Not in orbit");
        assertEquals(List.of(new Row("Not in orbit", "")),
                OrbitPanelText.compact(status, Optional.empty(), Optional.empty()));
        assertEquals(List.of("Not in orbit"), OrbitPanelText.minimised(status, Optional.empty()));
    }

    @Test
    void minimisedShowsTheEngineOnlyWhileItIsOn() {
        String first = "Alt 400.0 km  7,672.6 m/s";
        assertEquals(List.of(first), OrbitPanelText.minimised(PANEL, Optional.empty()));
        assertEquals(List.of(first),
                OrbitPanelText.minimised(PANEL, Optional.of(new Engine(0.4, false, false, 100))));
        assertEquals(List.of(first, "Throttle 40% · Firing"),
                OrbitPanelText.minimised(PANEL, Optional.of(new Engine(0.4, true, true, 100))));
        assertEquals("40% · Idle", new Engine(0.4, true, false, 100).value());
        assertEquals("40% · Out of fuel", new Engine(0.4, true, false, 0).value());
    }
}
