package task001;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Command line (contract, "Programming interface"): one JSON line with status, failureReason,
 * message, elapsedTime, position, velocity and diagnostics (every Diagnostics field, finalInvariants
 * printed as "final"); numbers in Java's shortest round-trip form (Double.toString), non-finite
 * numbers as null; exit codes 0 success, 2 propagation failure, 64 argument error. The values
 * must equal those of the public API for the same inputs, bit for bit.
 *
 * <p>The cases are run by the acceptance build (tasks cli-*) with :core:run's main class,
 * classpath and JVM arguments; this test reads their output from build/cli.
 */
class CliTest {

    static final double MU = 3.986004418e14;

    static Path dir() {
        String d = System.getProperty("acceptance.cliDir");
        assertNotNull(d, "acceptance.cliDir not set (run through the acceptance Gradle build)");
        return Path.of(d);
    }

    record Run(int exit, String stdout) {}

    static Run run(String name) throws IOException {
        Path code = dir().resolve(name + ".exit");
        assertTrue(Files.exists(code), "CLI case " + name + " was not run");
        String c = Files.readString(code, StandardCharsets.UTF_8).trim();
        int exit;
        try {
            exit = Integer.parseInt(c);
        } catch (NumberFormatException e) {
            return fail("CLI case " + name + ": " + c);
        }
        return new Run(exit, Files.readString(dir().resolve(name + ".out"), StandardCharsets.UTF_8));
    }

    static StateVector sv(double[] r, double[] v) {
        return new StateVector(new Vector3(r[0], r[1], r[2]), new Vector3(v[0], v[1], v[2]));
    }

    /** Runs a case and compares it with the API result for the same inputs and settings. */
    static void compare(String name, double[] r, double[] v, double mu, double dt, SolverSettings set, int expectedExit)
            throws IOException {
        Run run = run(name);
        PropagationResult api = new KeplerPropagator(set).propagate(sv(r, v), mu, dt);
        assertEquals(expectedExit, run.exit(), name + ": exit code; stdout: " + run.stdout());
        String[] lines = run.stdout().strip().split("\\R");
        assertEquals(1, lines.length, name + ": expected exactly one line, got:\n" + run.stdout());
        Object json = new Json(lines[0]).parse();
        assertTrue(json instanceof Map, name + ": not a JSON object: " + lines[0]);
        @SuppressWarnings("unchecked")
        Map<String, Object> o = (Map<String, Object>) json;
        List<String> problems = new ArrayList<>();
        for (String k : List.of("status", "failureReason", "message", "elapsedTime", "position", "velocity", "diagnostics")) {
            if (!o.containsKey(k)) {
                problems.add("missing field " + k);
            }
        }
        if (api instanceof PropagationResult.Success s) {
            expectString(problems, "status", o.get("status"), "success", true);
            if (o.get("failureReason") != null) {
                problems.add("failureReason on success: " + o.get("failureReason"));
            }
            number(problems, "elapsedTime", o.get("elapsedTime"), s.elapsedTime());
            vector(problems, "position", o.get("position"), s.state().position());
            vector(problems, "velocity", o.get("velocity"), s.state().velocity());
        } else {
            var f = (PropagationResult.Failure) api;
            expectString(problems, "status", o.get("status"), "failure", true);
            expectString(problems, "failureReason", o.get("failureReason"), f.reason().name(), false);
            if (!(o.get("message") instanceof String m) || m.isBlank()) {
                problems.add("failure without message");
            }
            for (String k : List.of("position", "velocity")) {
                if (o.get(k) != null) {
                    problems.add(k + " present on a failure (a Failure carries no state): " + o.get(k));
                }
            }
        }
        diagnostics(problems, o.get("diagnostics"), api.diagnostics());
        assertTrue(problems.isEmpty(), name + ": " + String.join("; ", problems) + "\n" + lines[0]);
    }

    static void expectString(List<String> p, String k, Object got, String want, boolean ignoreCase) {
        if (!(got instanceof String g) || !(ignoreCase ? g.equalsIgnoreCase(want) : g.equals(want))) {
            p.add(k + " = " + got + ", expected " + want);
        }
    }

    /** A double field: null if non-finite, else the token Double.toString prints, equal bit for bit. */
    static void number(List<String> p, String k, Object got, double want) {
        if (!Double.isFinite(want)) {
            if (got != null) {
                p.add(k + ": non-finite " + want + " must print as null, got " + got);
            }
            return;
        }
        if (!(got instanceof Num n)) {
            p.add(k + ": expected number " + want + ", got " + got);
            return;
        }
        if (Double.doubleToRawLongBits(Double.parseDouble(n.text())) != Double.doubleToRawLongBits(want)) {
            p.add(k + ": " + n.text() + " != API value " + Double.toString(want));
        } else if (!n.text().equals(Double.toString(want))) {
            p.add(k + ": printed " + n.text() + ", shortest round-trip form is " + Double.toString(want));
        }
    }

    /** A vector printed as [x, y, z] or {"x":..,"y":..,"z":..} (suite.md, ambiguity A5). */
    static void vector(List<String> p, String k, Object got, Vector3 want) {
        Object x;
        Object y;
        Object z;
        if (got instanceof List<?> l && l.size() == 3) {
            x = l.get(0);
            y = l.get(1);
            z = l.get(2);
        } else if (got instanceof Map<?, ?> m) {
            x = m.get("x");
            y = m.get("y");
            z = m.get("z");
        } else {
            p.add(k + ": not a vector: " + got);
            return;
        }
        number(p, k + ".x", x, want.x());
        number(p, k + ".y", y, want.y());
        number(p, k + ".z", z, want.z());
    }

    /** Every Diagnostics component, finalInvariants as "final"; nested records compared by component name. */
    static void diagnostics(List<String> p, Object got, Diagnostics want) {
        if (!(got instanceof Map<?, ?> m)) {
            p.add("diagnostics is not an object: " + got);
            return;
        }
        for (RecordComponent c : Diagnostics.class.getRecordComponents()) {
            String key = c.getName().equals("finalInvariants") ? "final" : c.getName();
            if (!m.containsKey(key)) {
                p.add("diagnostics." + key + " missing");
                continue;
            }
            value(p, "diagnostics." + key, m.get(key), get(c, want));
        }
    }

    static Object get(RecordComponent c, Object rec) {
        try {
            return c.getAccessor().invoke(rec);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void value(List<String> p, String k, Object got, Object want) {
        if (want == null) {
            if (got != null) {
                p.add(k + ": expected null, got " + got);
            }
        } else if (want instanceof Double d) {
            number(p, k, got, d);
        } else if (want instanceof Integer || want instanceof Long) {
            if (!(got instanceof Num n) || !n.text().equals(want.toString())) {
                p.add(k + ": " + got + " != " + want);
            }
        } else if (want instanceof Boolean b) {
            if (!b.equals(got)) {
                p.add(k + ": " + got + " != " + b);
            }
        } else if (want instanceof String || want instanceof Enum<?>) {
            if (!(got instanceof String g) || !g.equals(want instanceof Enum<?> e ? e.name() : want)) {
                p.add(k + ": " + got + " != " + want);
            }
        } else if (want instanceof Vector3 v) {
            vector(p, k, got, v);
        } else if (want instanceof Record r) {
            if (!(got instanceof Map<?, ?> m)) {
                p.add(k + ": expected an object for " + r.getClass().getSimpleName() + ", got " + got);
                return;
            }
            for (RecordComponent c : r.getClass().getRecordComponents()) {
                if (!m.containsKey(c.getName())) {
                    p.add(k + "." + c.getName() + " missing");
                } else {
                    value(p, k + "." + c.getName(), m.get(c.getName()), get(c, r));
                }
            }
        } else {
            p.add(k + ": unhandled type " + want.getClass());
        }
    }

    static final double[] R = {7_000_000, 0, 0};

    @Test
    void successes() throws IOException {
        compare("success", R, new double[] {0, 7546.053290107542, 0}, MU, 1457.1291594215038, SolverSettings.DEFAULT, 0);
        compare("success3d", new double[] {-3000000, 4000000, 12000000}, new double[] {2000.5, -1500.25, 750.125}, MU, -2500.75,
                SolverSettings.DEFAULT, 0);
        compare("negzero", R, new double[] {0, 9241.990066306838, 0}, MU, -0.0, SolverSettings.DEFAULT, 0);
        compare("settings", R, new double[] {0, 9241.990066306838, 0}, MU, 2809.5064817909283, new SolverSettings(32, 1e-10, 1e-5), 0);
    }

    @Test
    void failures() throws IOException {
        compare("invalid", R, new double[] {0, 7546, 0}, -1, 1000, SolverSettings.DEFAULT, 2);
        compare("radial", R, new double[] {1000, 0, 0}, MU, 1000, SolverSettings.DEFAULT, 2);
        compare("mindist", R, new double[] {-5000, 0.001, 0}, MU, 2000, SolverSettings.DEFAULT, 2);
    }

    @Test
    void argumentErrors() throws IOException {
        for (String c : List.of("argMissing", "argBadNumber", "argBadVector")) {
            assertEquals(64, run(c).exit(), c + ": argument error must exit 64");
        }
    }

    // ------------------------------------------------------------------ minimal JSON reader

    /** A JSON number, kept as its source text. */
    record Num(String text) {}

    static final class Json {
        final String s;
        int i;

        Json(String s) {
            this.s = s;
        }

        Object parse() {
            Object v = value();
            ws();
            if (i != s.length()) {
                throw new IllegalArgumentException("trailing text at " + i + ": " + s);
            }
            return v;
        }

        void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        Object value() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                i++;
                Map<String, Object> m = new LinkedHashMap<>();
                ws();
                if (s.charAt(i) == '}') {
                    i++;
                    return m;
                }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    expect(':');
                    m.put(k, value());
                    ws();
                    if (s.charAt(i) == ',') {
                        i++;
                    } else {
                        expect('}');
                        return m;
                    }
                }
            }
            if (c == '[') {
                i++;
                List<Object> l = new ArrayList<>();
                ws();
                if (s.charAt(i) == ']') {
                    i++;
                    return l;
                }
                while (true) {
                    l.add(value());
                    ws();
                    if (s.charAt(i) == ',') {
                        i++;
                    } else {
                        expect(']');
                        return l;
                    }
                }
            }
            if (c == '"') {
                return string();
            }
            if (s.startsWith("null", i)) {
                i += 4;
                return null;
            }
            if (s.startsWith("true", i)) {
                i += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", i)) {
                i += 5;
                return Boolean.FALSE;
            }
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            if (st == i) {
                throw new IllegalArgumentException("unexpected '" + c + "' at " + i + ": " + s);
            }
            String t = s.substring(st, i);
            if (!t.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) {
                throw new IllegalArgumentException("not a JSON number: " + t);
            }
            return new Num(t);
        }

        String string() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (s.charAt(i) != '"') {
                char c = s.charAt(i++);
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n' -> b.append('\n');
                        case 't' -> b.append('\t');
                        case 'r' -> b.append('\r');
                        case 'b' -> b.append('\b');
                        case 'f' -> b.append('\f');
                        case 'u' -> {
                            b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                        default -> b.append(e);
                    }
                } else {
                    b.append(c);
                }
            }
            i++;
            return b.toString();
        }

        void expect(char c) {
            if (i >= s.length() || s.charAt(i) != c) {
                throw new IllegalArgumentException("expected '" + c + "' at " + i + " in " + s.toLowerCase(Locale.ROOT));
            }
            i++;
        }
    }
}
