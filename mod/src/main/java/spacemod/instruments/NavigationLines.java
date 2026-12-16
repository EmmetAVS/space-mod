package spacemod.instruments;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import spacemod.orbit.Vector3;

/** Player-facing text for the navigation panel. */
public final class NavigationLines {
    public static List<String> values(String craftId, NavigationReadout readout, Optional<Fuel> fuel) {
        Vector3 position = readout.position();
        return List.of(
                header(craftId, readout.body()),
                row("ALT", kilometres(readout.altitudeMetres())),
                row("SPEED", decimal(readout.speedMetresPerSecond(), "m/s")),
                row("Ap", Double.isFinite(readout.apoapsisAltitudeMetres())
                        ? kilometres(readout.apoapsisAltitudeMetres()) : "open"),
                row("Pe", kilometres(readout.periapsisAltitudeMetres())),
                row("PERIOD", period(readout.periodSeconds())),
                row("FUEL", fuel.map(NavigationLines::fuelText).orElse("not modelled")),
                row("POS X", kilometres(position.x())),
                row("POS Y", kilometres(position.y())),
                row("POS Z", kilometres(position.z())));
    }

    public static List<String> notOrbiting(String craftId) {
        return List.of("NAV " + craftId, "NOT IN ORBIT");
    }

    public static List<String> unavailable(String craftId, String bodyId) {
        return List.of(header(craftId, bodyId), "NO ORBIT STATE");
    }

    private static String header(String craftId, String bodyId) {
        String name = bodyId.substring(bodyId.lastIndexOf(':') + 1);
        String body = name.isEmpty() ? bodyId
                : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
        return "NAV " + craftId + "  " + body;
    }

    private static String row(String label, String value) {
        return String.format(Locale.ROOT, "%-6s %12s", label, value);
    }

    private static String kilometres(double metres) {
        return decimal(metres / 1000, "km");
    }

    private static String decimal(double value, String unit) {
        String number = String.format(Locale.ROOT, "%,.1f", value);
        return (number.equals("-0.0") ? "0.0" : number) + " " + unit;
    }

    private static String period(double seconds) {
        if (!Double.isFinite(seconds)) {
            return "open";
        }
        long total = Math.round(seconds);
        long days = total / 86_400;
        String time = total / 3_600 % 24 + "h " + total / 60 % 60 + "m " + total % 60 + "s";
        return days == 0 ? time : String.format(Locale.ROOT, "%,dd %s", days, time);
    }

    private static String fuelText(Fuel fuel) {
        if (fuel.capacityKilograms() <= 0) {
            return String.format(Locale.ROOT, "%,.0f kg", fuel.kilograms());
        }
        return String.format(Locale.ROOT, "%,.0f / %,.0f kg (%,.0f%%)",
                fuel.kilograms(), fuel.capacityKilograms(), 100 * fuel.kilograms() / fuel.capacityKilograms());
    }

    private NavigationLines() {}
}
