package region01.math;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;

/**
 * Spec R7: the largest vertical native distance of B from A over one orbit, by separation and by the
 * orbit's inclination to the ecliptic. Native "up" is ecliptic north (CORE-02 §5), so it is the
 * largest |z| of the astronomical difference.
 */
public final class Excursion {
    private static final double[] SEPARATIONS = {10, 100, 1_000, 10_000};
    private static final double[] INCLINATIONS = {0, 23.4, 52, 75, 90};

    /** {@code across}: B's plane is tilted so that it leaves A's plane by the separation. */
    public static double largestVertical(double separation, double inclination, boolean across) {
        Body earth = Bodies.CATALOG.body(BodyCatalog.EARTH);
        double radius = earth.radius() + Scenarios.ALTITUDE;
        double period = 2 * Math.PI * Math.sqrt(radius * radius * radius / earth.mu());
        StateVector a = Placement.circular(earth, Scenarios.ALTITUDE, 0);
        StateVector b = across ? Scenarios.aboutX(a, Math.asin(separation / radius))
                : Scenarios.aboutZ(a, -separation / radius);
        double i = Math.toRadians(inclination);
        long[] times = new long[721];
        for (int k = 0; k < times.length; k++) {
            times[k] = Math.round(period * k / (times.length - 1) * 1e6);
        }
        List<StateVector> relative = RelativeReference.relativeStates(
                new AstroState(earth.id(), 0, Scenarios.aboutX(a, i)),
                new AstroState(earth.id(), 0, Scenarios.aboutX(b, i)), earth.mu(), times, 1);
        return relative.stream().mapToDouble(s -> Math.abs(s.position().z())).max().orElseThrow();
    }

    public static void main(String[] args) throws IOException {
        Path directory = Path.of(args[0]);
        Files.createDirectories(directory);
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(directory.resolve("excursion.md")))) {
            print(out, "# Largest vertical excursion (REGION-01, spec R7)");
            print(out, "");
            print(out, "Largest native vertical distance of B from A over one orbit, 400 km circular about the"
                    + " Earth. Written by `./gradlew -p prototypes/REGION-01 excursionTable`.");
            print(out, "");
            StringBuilder head = new StringBuilder("| Separation |");
            StringBuilder rule = new StringBuilder("| --- |");
            for (double i : INCLINATIONS) {
                head.append(String.format(Locale.ROOT, " %s° |", i == Math.rint(i) ? "" + (int) i : "" + i));
                rule.append(" --- |");
            }
            print(out, head.toString());
            print(out, rule.toString());
            for (boolean across : new boolean[] {false, true}) {
                for (double separation : SEPARATIONS) {
                    StringBuilder row = new StringBuilder(String.format(Locale.ROOT, "| %.0f m %s |", separation,
                            across ? "across the plane" : "along the flight"));
                    for (double inclination : INCLINATIONS) {
                        row.append(String.format(Locale.ROOT, " %.1f m |",
                                largestVertical(separation, inclination, across)));
                    }
                    print(out, row.toString());
                }
            }
        }
    }

    private static void print(PrintWriter out, String line) {
        out.println(line);
        System.out.println(line);
    }
}
