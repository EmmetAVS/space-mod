package spacemod.instruments;

import java.util.Locale;
import java.util.UUID;

/** A target's name and values as the panel, the marker and the computer show them (UI-05). */
public record TargetText(String name, String distance, String closing) {
    public static final String TITLE = "TARGET";
    public static final String DISTANCE = "Distance";

    public static TargetText of(String name, TargetReadout readout) {
        return new TargetText(name, distance(readout.distance()), closing(readout.closingSpeed()));
    }

    public static String craftName(UUID id) {
        return "Craft " + id.toString().substring(0, 8);
    }

    public static String distance(double metres) {
        return metres < 10_000 ? String.format(Locale.ROOT, "%,.0f m", metres)
                : String.format(Locale.ROOT, "%,.1f km", metres / 1000);
    }

    public static String closing(double metresPerSecond) {
        String size = String.format(Locale.ROOT, "%,.1f", Math.abs(metresPerSecond));
        if (size.equals("0.0")) {
            return "0.0 m/s";
        }
        return (metresPerSecond > 0 ? "closing " : "receding ") + size + " m/s";
    }
}
