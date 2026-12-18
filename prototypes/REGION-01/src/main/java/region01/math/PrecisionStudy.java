package region01.math;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Spec R6, relative-position precision: {@code r_B − r_A} from the product's coasting propagation of
 * each craft, against {@link RelativeReference}. Writes {@code precision.md} in the directory given.
 */
public final class PrecisionStudy {
    private static final long SECOND = 1_000_000;
    private static final long TICK = 50_000;
    private static final double[] SEPARATIONS = {10, 100, 1_000, 10_000};

    /**
     * One orbit to study: {@code a} at time 0, evaluated to {@code length} seconds, every tick for the
     * first {@code fine} seconds.
     */
    public record Case(String name, String body, StateVector a, double length, double fine, double step) {}

    public record Figure(double largestError, double largestTickDeparture, int samples) {}

    public static List<Case> cases() {
        Body earth = Bodies.CATALOG.body(BodyCatalog.EARTH);
        Body moon = Bodies.CATALOG.body(BodyCatalog.MOON);
        Body sun = Bodies.CATALOG.body(BodyCatalog.SUN);
        double geostationary = 42_164_000 - earth.radius();
        double periapsis = earth.radius() + 400_000;
        double a = periapsis / (1 - 0.7);
        StateVector atPeriapsis = new StateVector(new Vector3(periapsis, 0, 0),
                new Vector3(0, Math.sqrt(earth.mu() * (1 + 0.7) / periapsis), 0));
        StateVector before = ((PropagationResult.Success) new KeplerPropagator()
                .propagate(atPeriapsis, earth.mu(), -600)).state();
        double au = 149_597_870_700.0;
        return List.of(
                circular("Earth 400 km", earth, 400_000, 0.05),
                circular("Earth geostationary", earth, geostationary, 0.05),
                new Case("Earth e = 0.7, from 10 min before periapsis", earth.id(), before,
                        2 * Math.PI * Math.sqrt(a * a * a / earth.mu()), 1200, 0.05),
                circular("Moon 100 km", moon, 100_000, 0.05),
                new Case("Sun 1 au (one day)", sun.id(), Placement.circular(sun, au - sun.radius(), 0),
                        86_400, 600, 10));
    }

    private static Case circular(String name, Body body, double altitude, double step) {
        double r = body.radius() + altitude;
        return new Case(name, body.id(), Placement.circular(body, altitude, 0),
                2 * Math.PI * Math.sqrt(r * r * r / body.mu()), 600, step);
    }

    /** B is A's state turned back along the same orbit by about {@code separation} metres. */
    public static Figure measure(Case study, double separation) {
        double mu = Bodies.CATALOG.body(study.body()).mu();
        AstroState a0 = new AstroState(study.body(), 0, study.a());
        AstroState b0 = new AstroState(study.body(), 0,
                Scenarios.aboutZ(study.a(), -separation / study.a().position().norm()));
        List<Long> at = new ArrayList<>();
        long fine = (long) (Math.min(study.fine(), study.length()) * SECOND);
        for (long t = 0; t <= fine; t += TICK) {
            at.add(t);
        }
        for (long t = fine + SECOND; t <= (long) (study.length() * SECOND); t += SECOND) {
            at.add(t);
        }
        long[] times = at.stream().mapToLong(Long::longValue).toArray();
        List<StateVector> reference = RelativeReference.relativeStates(a0, b0, mu, times, study.step());
        CoastingOrbit a = new CoastingOrbit(a0, Bodies.CATALOG);
        CoastingOrbit b = new CoastingOrbit(b0, Bodies.CATALOG);
        double worst = 0;
        double departure = 0;
        Vector3 previous = null;
        for (int i = 0; i < times.length; i++) {
            Vector3 product = position(b, times[i]).minus(position(a, times[i]));
            Vector3 error = product.minus(reference.get(i).position());
            worst = Math.max(worst, error.norm());
            if (previous != null && times[i] - times[i - 1] == TICK) {
                departure = Math.max(departure, error.minus(previous).norm());
            }
            previous = error;
        }
        return new Figure(worst, departure, times.length);
    }

    private static Vector3 position(CoastingOrbit orbit, long t) {
        return ((CoastingOrbit.At) orbit.stateAt(t)).state().state().position();
    }

    public static void main(String[] args) throws IOException {
        Path directory = Path.of(args[0]);
        Files.createDirectories(directory);
        Path file = directory.resolve("precision.md");
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file))) {
            print(out, "# Precision of relative positions (REGION-01, spec R6)");
            print(out, "");
            print(out, "`r_B − r_A` from two `CoastingOrbit`s, as the product computes it, against the difference"
                    + " integrated directly (`region01.math.RelativeReference`). Sampled every tick for the first"
                    + " 10 minutes (20 for the eccentric orbit) and every second after. Written by"
                    + " `./gradlew -p prototypes/REGION-01 precisionStudy`.");
            print(out, "");
            print(out, "| Orbit | Separation | Largest error | Largest tick-to-tick departure | Samples |");
            print(out, "| --- | --- | --- | --- | --- |");
            for (Case study : cases()) {
                for (double separation : SEPARATIONS) {
                    long start = System.nanoTime();
                    Figure figure = measure(study, separation);
                    String row = String.format(Locale.ROOT, "| %s | %.0f m | %.3g mm | %.3g mm | %d |", study.name(),
                            separation, figure.largestError() * 1000, figure.largestTickDeparture() * 1000,
                            figure.samples());
                    print(out, row);
                    System.out.printf(Locale.ROOT, "  (%.1f s)%n", (System.nanoTime() - start) / 1e9);
                }
            }
        }
    }

    private static void print(PrintWriter out, String line) {
        out.println(line);
        System.out.println(line);
    }
}
