package p01;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The output of {@code /spacemod craft record} (R6), with its form checked while parsing. */
public record Rec(Map<String, String> values) {
    private static final List<String> ALWAYS = List.of("id", "representation", "dimension", "loaded",
            "position", "region", "rotation", "fuel_kg", "infinite_fuel",
            "seat0", "seat1", "seat2", "seat3", "absent", "time",
            "trajectory");
    private static final List<String> TRAJECTORY = List.of("body", "anchor_time", "anchor_state",
            "accuracy_lost", "state", "state_guaranteed");

    static Rec parse(List<String> lines) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : lines) {
            int eq = line.indexOf('=');
            assertTrue(eq > 0, "R6 record: not a name=value line: '" + line + "' in " + lines);
            values.put(line.substring(0, eq), line.substring(eq + 1));
        }
        List<String> names = new ArrayList<>(ALWAYS);
        if (!"none".equals(values.get("trajectory"))) {
            names.addAll(TRAJECTORY);
        }
        assertEquals(names, new ArrayList<>(values.keySet()), "R6 record: names and their order");
        assertEquals(names.size(), lines.size(), "R6 record: one line each: " + lines);
        assertEquals("spacemod:placeholder", values.get("representation"));
        assertEquals("spacemod:space", values.get("dimension"));
        assertTrue(values.get("loaded").equals("true") || values.get("loaded").equals("false"));
        String infinite = values.get("infinite_fuel");
        assertTrue(infinite.equals("true") || infinite.equals("false"), "infinite_fuel=" + infinite);
        // REGION-04 R9: an ID or none; an orbiting craft in no region has no position, any other craft has one.
        String region = values.get("region");
        if (!region.equals("none")) {
            assertEquals(region, java.util.UUID.fromString(region).toString(), "region=" + region);
        }
        boolean orbiting = !"none".equals(values.get("trajectory"));
        assertTrue(orbiting || region.equals("none"), "a craft that is not orbiting has no region: " + values);
        assertEquals(orbiting && region.equals("none"), values.get("position").equals("none"),
                "position=none exactly for an orbiting craft in no region: " + values);
        return new Rec(values);
    }

    public String id() {
        return values.get("id");
    }

    public boolean loaded() {
        return values.get("loaded").equals("true");
    }

    /** The region's ID, or {@code none}. */
    public String region() {
        return values.get("region");
    }

    /** REGION-04 R1, R9: an orbiting craft in no region has no Minecraft position. */
    public void assertNowhere() {
        assertEquals("none", region(), "region: " + values);
        assertEquals("none", values.get("position"), "position: " + values);
    }

    private static double[] numbers(String text, int count) {
        String[] parts = text.split(" ", -1);
        assertEquals(count, parts.length, "numbers separated by single spaces: '" + text + "'");
        double[] out = new double[count];
        for (int i = 0; i < count; i++) {
            out[i] = Double.parseDouble(parts[i]);
        }
        return out;
    }

    public double[] position() {
        return numbers(values.get("position"), 3);
    }

    public double[] rotation() {
        return numbers(values.get("rotation"), 4);
    }

    public double fuel() {
        return numbers(values.get("fuel_kg"), 1)[0];
    }

    public boolean infiniteFuel() {
        return values.get("infinite_fuel").equals("true");
    }

    public String seat(int seat) {
        return values.get("seat" + seat);
    }

    /** UUID text to seat number, for the absent players aboard. */
    public Map<String, Integer> absent() {
        Map<String, Integer> out = new LinkedHashMap<>();
        String text = values.get("absent");
        if (text.equals("none")) {
            return out;
        }
        for (String entry : text.split(" ", -1)) {
            String[] parts = entry.split(":");
            assertEquals(2, parts.length, "R6 absent entry: '" + text + "'");
            assertTrue(out.put(parts[0], Integer.parseInt(parts[1])) == null, "absent twice: " + text);
        }
        return out;
    }

    public long time() {
        return Long.parseLong(values.get("time"));
    }

    public boolean orbiting() {
        String t = values.get("trajectory");
        assertTrue(t.equals("none") || t.equals("spacemod:kepler-coast"), "trajectory=" + t);
        return !t.equals("none");
    }

    public String body() {
        return values.get("body");
    }

    public long anchorTime() {
        return Long.parseLong(values.get("anchor_time"));
    }

    public double[] anchorState() {
        return numbers(values.get("anchor_state"), 6);
    }

    public AstroState anchor() {
        return Coast.state(body(), anchorTime(), anchorState());
    }

    public boolean accuracyLost() {
        return Boolean.parseBoolean(values.get("accuracy_lost"));
    }

    public boolean stateUnavailable() {
        return values.get("state").startsWith("unavailable ");
    }

    public double[] state() {
        return numbers(values.get("state"), 6);
    }

    public boolean stateGuaranteed() {
        String v = values.get("state_guaranteed");
        assertTrue(v.equals("true") || v.equals("false"), "state_guaranteed=" + v);
        return Boolean.parseBoolean(v);
    }

    static StateVector vector(double[] s) {
        return new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5]));
    }
}
