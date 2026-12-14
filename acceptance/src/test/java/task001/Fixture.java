package task001;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * One reference case produced by {@code acceptance/reference/generate_fixtures.py}.
 *
 * <p>Inputs are binary64 values; the expected state is the exact solution for those
 * inputs, to 25 significant digits, computed independently of the engine.
 */
public record Fixture(
        String id,
        String group,
        boolean expectSuccess,
        double[] r0,
        double[] v0,
        double mu,
        double dt,
        BigDecimal[] r,
        BigDecimal[] v,
        String conic,
        double eccentricity,
        double periods,
        double kappaR,
        double kappaV,
        double minDist,
        double periapsis) {

    public StateVector initial() {
        return new StateVector(new Vector3(r0[0], r0[1], r0[2]), new Vector3(v0[0], v0[1], v0[2]));
    }

    public boolean periodic() {
        return periods >= 0;
    }

    @Override
    public String toString() {
        return id;
    }

    private static List<Fixture> all;

    public static synchronized List<Fixture> all() {
        if (all == null) {
            all = load();
        }
        return all;
    }

    public static List<Fixture> where(Predicate<Fixture> p) {
        return all().stream().filter(p).toList();
    }

    public static Fixture byId(String id) {
        return all().stream().filter(f -> f.id.equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no fixture " + id));
    }

    private static List<Fixture> load() {
        try (InputStream in = Fixture.class.getResourceAsStream("/task001/fixtures.csv")) {
            if (in == null) {
                throw new IllegalStateException("fixtures.csv not on the test classpath");
            }
            return parse(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The V2 held-out cases: heldout.csv in the directory named by the system property
     * acceptance.heldout (Gradle property -Pacceptance.heldout=DIR), or null if not given.
     */
    public static List<Fixture> heldOut() {
        String dir = System.getProperty("acceptance.heldout");
        if (dir == null || dir.isBlank()) {
            return null;
        }
        try (InputStream in = java.nio.file.Files.newInputStream(java.nio.file.Path.of(dir, "heldout.csv"))) {
            return parse(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<Fixture> parse(InputStream in) throws IOException {
        List<Fixture> out = new ArrayList<>();
        {
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            boolean header = true;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("#") || line.isBlank()) {
                    continue;
                }
                if (header) {
                    header = false;
                    continue;
                }
                String[] c = line.split(",", -1);
                if (c.length != 24) {
                    throw new IllegalStateException("bad fixture line: " + line);
                }
                boolean ok = c[2].equals("OK");
                BigDecimal[] r = ok ? new BigDecimal[] {bd(c[11]), bd(c[12]), bd(c[13])} : null;
                BigDecimal[] v = ok ? new BigDecimal[] {bd(c[14]), bd(c[15]), bd(c[16])} : null;
                out.add(new Fixture(c[0], c[1], ok,
                        new double[] {d(c[3]), d(c[4]), d(c[5])},
                        new double[] {d(c[6]), d(c[7]), d(c[8])},
                        d(c[9]), d(c[10]), r, v, c[17], d(c[18]), d(c[19]), d(c[20]), d(c[21]),
                        d(c[22]), d(c[23])));
            }
        }
        if (out.size() < 100) {
            throw new IllegalStateException("too few fixtures: " + out.size());
        }
        return List.copyOf(out);
    }

    private static double d(String s) {
        return Double.parseDouble(s);
    }

    private static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }
}
