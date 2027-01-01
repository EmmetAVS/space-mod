package spacemod.instruments;

import java.util.Locale;
import java.util.UUID;

/** Contacts' names, distances and speeds as every display writes them (UI-06 R6). */
public final class TargetText {
    private static final String CRAFT = "Craft ";

    public static String craftName(UUID id) {
        return CRAFT + id.toString().substring(0, 8);
    }

    /** The name as the in-flight displays write it: a craft's without the word (UI-06 "Name"). */
    public static String shortName(String name) {
        return name.startsWith(CRAFT) ? name.substring(CRAFT.length()) : name;
    }

    /** The number and its unit, apart for the computer's columns. */
    public static String[] distanceParts(double metres) {
        // Rounded first, so that no value is written past its own band.
        if (Math.round(metres) < 10_000) {
            return new String[] {String.format(Locale.ROOT, "%,d", Math.round(metres)), "m"};
        }
        if (Math.round(metres / 100) < 1000) {
            return new String[] {String.format(Locale.ROOT, "%,.1f", metres / 1000), "km"};
        }
        return new String[] {String.format(Locale.ROOT, "%,d", Math.round(metres / 1000)), "km"};
    }

    public static String distance(double metres) {
        String[] parts = distanceParts(metres);
        return parts[0] + " " + parts[1];
    }

    /** One decimal, signed, without a unit: positive while closing. */
    public static String closing(double metresPerSecond) {
        String size = String.format(Locale.ROOT, "%,.1f", Math.abs(metresPerSecond));
        if (size.equals("0.0")) {
            return size;
        }
        return (metresPerSecond > 0 ? "+" : "-") + size;
    }

    private TargetText() {}
}
