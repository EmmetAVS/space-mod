package spacemod.instruments;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** What the orbit panel says in its compact and minimised sizes (UI-06 R8). */
public final class OrbitPanelText {
    public record Row(String label, String value) {}

    /** What the pilot, and nobody else, is told of the engine. */
    public record Engine(double throttle, boolean enabled, boolean thrusting, double fuelKg) {
        public String value() {
            String status = fuelKg == 0 ? "Out of fuel" : !enabled ? "Off" : thrusting ? "Firing" : "Idle";
            return Math.round(throttle * 100) + "% · " + status;
        }

        public String line() {
            return "Throttle " + value();
        }
    }

    /** Below the title. */
    public static List<Row> compact(NavigationPanel panel, Optional<Fuel> fuel, Optional<Engine> pilot) {
        List<Row> rows = new ArrayList<>();
        if (panel instanceof NavigationPanel.Readings readings) {
            NavigationText values = readings.values();
            rows.add(new Row("Alt", values.altitude()));
            rows.add(new Row("Speed", values.speed()));
            rows.add(new Row("Ap", values.apoapsis()));
            rows.add(new Row("Pe", values.periapsis()));
            rows.add(new Row("Period", values.period()));
            rows.add(new Row("Fuel", fuel.map(f -> f.infinite() ? "infinite"
                    : String.format(Locale.ROOT, "%,.0f kg", f.kilograms())).orElse("not modelled")));
        } else if (panel instanceof NavigationPanel.Status status) {
            rows.add(new Row(status.message(), ""));
        }
        pilot.ifPresent(engine -> rows.add(new Row("Throttle", engine.value())));
        return rows;
    }

    public static List<String> minimised(NavigationPanel panel, Optional<Engine> pilot) {
        List<String> lines = new ArrayList<>();
        if (panel instanceof NavigationPanel.Readings readings) {
            lines.add("Alt " + readings.values().altitude() + "  " + readings.values().speed());
        } else if (panel instanceof NavigationPanel.Status status) {
            lines.add(status.message());
        }
        pilot.filter(Engine::enabled).ifPresent(engine -> lines.add(engine.line()));
        return lines;
    }

    private OrbitPanelText() {}
}
