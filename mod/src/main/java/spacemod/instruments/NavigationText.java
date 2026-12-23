package spacemod.instruments;

import java.util.Locale;
import java.util.Optional;
import spacemod.orbit.Vector3;

/** Formatted instrument values, independent of where they are drawn. */
public record NavigationText(String altitude, String speed, String apoapsis, String periapsis,
        String period, String fuel, String x, String y, String z) {
    public static final String ALTITUDE = "ALTITUDE";
    public static final String SPEED = "SPEED";
    public static final String APOAPSIS = "Apoapsis";
    public static final String PERIAPSIS = "Periapsis";
    public static final String PERIOD = "Period";
    public static final String FUEL = "Fuel";
    public static final String POSITION = "Body-centered position (km)";
    public static final String X = "X";
    public static final String Y = "Y";
    public static final String Z = "Z";

    public static NavigationText of(NavigationReadout readout, Optional<Fuel> fuel) {
        Vector3 position = readout.position();
        return new NavigationText(
                kilometres(readout.altitudeMetres()),
                decimal(readout.speedMetresPerSecond()) + " m/s",
                Double.isFinite(readout.apoapsisAltitudeMetres())
                        ? kilometres(readout.apoapsisAltitudeMetres()) : "open",
                kilometres(readout.periapsisAltitudeMetres()),
                period(readout.periodSeconds()),
                fuel.map(NavigationText::fuelText).orElse("not modelled"),
                decimal(position.x() / 1000), decimal(position.y() / 1000), decimal(position.z() / 1000));
    }

    static String bodyName(String bodyId) {
        String name = bodyId.substring(bodyId.lastIndexOf(':') + 1);
        return name.isEmpty() ? bodyId
                : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    private static String kilometres(double metres) {
        return decimal(metres / 1000) + " km";
    }

    private static String decimal(double value) {
        String number = String.format(Locale.ROOT, "%,.1f", value);
        return number.equals("-0.0") ? "0.0" : number;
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
        return amountText(fuel) + (fuel.infinite() ? ", infinite fuel" : "");
    }

    private static String amountText(Fuel fuel) {
        if (fuel.capacityKilograms() <= 0) {
            return String.format(Locale.ROOT, "%,.0f kg", fuel.kilograms());
        }
        return String.format(Locale.ROOT, "%,.0f / %,.0f kg (%,.0f%%)",
                fuel.kilograms(), fuel.capacityKilograms(), 100 * fuel.kilograms() / fuel.capacityKilograms());
    }
}
