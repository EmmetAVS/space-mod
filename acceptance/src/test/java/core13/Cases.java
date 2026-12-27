package core13;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The reference cases of acceptance/core13/reference/generate.py. */
final class Cases {
    private Cases() {}

    /**
     * One span. {@code r} and {@code v} are the exact final state, null where the span must fail;
     * {@code periods} is negative without a period; {@code margin} is d_min / (f |r0|) - 1.
     */
    record Case(String id, String group, boolean fails, boolean supported, double fraction, double[] r0, double[] v0,
            double mu, double dt, BigDecimal[] r, BigDecimal[] v, double kappaR, double kappaV, String conic,
            double e, double periods, double margin) {
        StateVector state() {
            return new StateVector(new Vector3(r0[0], r0[1], r0[2]), new Vector3(v0[0], v0[1], v0[2]));
        }

        String describe() {
            return id + " (" + conic + " e=" + e + " d_min/c-1=" + margin + "): f=" + fraction + " mu=" + mu + " r0="
                + java.util.Arrays.toString(r0) + " v0=" + java.util.Arrays.toString(v0) + " dt=" + dt;
        }
    }

    static List<Case> load(String file) {
        List<Case> out = new ArrayList<>();
        try (var in = new BufferedReader(new InputStreamReader(
                Cases.class.getResourceAsStream("/core13/" + file), StandardCharsets.UTF_8))) {
            boolean header = true;
            for (String line; (line = in.readLine()) != null;) {
                if (line.startsWith("#")) {
                    continue;
                }
                if (header) {
                    header = false;
                    continue;
                }
                String[] c = line.split(",", -1);
                if (c.length != 25) {
                    throw new IllegalStateException("bad line: " + line);
                }
                boolean fails = c[2].equals("FAIL");
                out.add(new Case(c[0], c[1], fails, c[3].equals("in"), d(c[4]), three(c, 5), three(c, 8), d(c[11]),
                    d(c[12]), fails ? null : exact(c, 13), fails ? null : exact(c, 16), fails ? Double.NaN : d(c[19]),
                    fails ? Double.NaN : d(c[20]), c[21], d(c[22]), c[23].isEmpty() ? -1 : d(c[23]), d(c[24])));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static double d(String s) {
        return Double.parseDouble(s);
    }

    private static double[] three(String[] c, int i) {
        return new double[] {d(c[i]), d(c[i + 1]), d(c[i + 2])};
    }

    private static BigDecimal[] exact(String[] c, int i) {
        return new BigDecimal[] {new BigDecimal(c[i]), new BigDecimal(c[i + 1]), new BigDecimal(c[i + 2])};
    }

    /** Collects violations, so that one test reports their number and the first few. */
    static final class Failures {
        private final List<String> first = new ArrayList<>();
        private int count;

        synchronized void add(String message) {
            if (count++ < 10) {
                first.add(message);
            }
        }

        synchronized int count() {
            return count;
        }

        synchronized void check(String what) {
            if (count > 0) {
                org.junit.jupiter.api.Assertions.fail(what + ": " + count + " violations, the first " + first.size()
                    + ":\n  " + String.join("\n  ", first));
            }
        }
    }
}
