package r04;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The {@code name=value} output of the record commands (R9), with names and order checked. */
public record Out(Map<String, String> values) {

    private static final List<String> REGION = List.of("id", "anchor", "time", "body", "origin",
            "merge_distance", "split_distance", "craft", "players", "structure");
    private static final List<String> STRUCTURE = List.of("id", "region", "anchor", "box", "time", "trajectory",
            "body", "anchor_time", "anchor_state", "accuracy_lost", "state", "state_guaranteed");
    private static final List<String> CRAFT_HEAD = List.of("id", "representation", "dimension", "loaded",
            "position", "region", "rotation", "fuel_kg", "infinite_fuel",
            "seat0", "seat1", "seat2", "seat3", "absent", "time", "trajectory");
    private static final List<String> TRAJECTORY = List.of("body", "anchor_time", "anchor_state",
            "accuracy_lost", "state", "state_guaranteed");

    private static Out parse(List<String> lines) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : lines) {
            int eq = line.indexOf('=');
            assertTrue(eq > 0, "not a name=value line: '" + line + "' in " + lines);
            assertTrue(values.put(line.substring(0, eq), line.substring(eq + 1)) == null, "twice: " + lines);
        }
        return new Out(values);
    }

    private Out expect(List<String> names) {
        assertEquals(names, new ArrayList<>(values.keySet()), "R9: names and their order");
        return this;
    }

    public static Out region(List<String> lines) {
        return parse(lines).expect(REGION);
    }

    public static Out structure(List<String> lines) {
        return parse(lines).expect(STRUCTURE);
    }

    public static Out craft(List<String> lines) {
        Out out = parse(lines);
        List<String> names = new ArrayList<>(CRAFT_HEAD);
        if (!"none".equals(out.values.get("trajectory"))) {
            names.addAll(TRAJECTORY);
        }
        return out.expect(names);
    }

    public static Out player(List<String> lines) {
        Out out = parse(lines);
        List<String> names = new ArrayList<>(List.of("player", "region", "time", "position"));
        if (out.values.containsKey("state")) {
            names.add("body");
            names.add("state");
        }
        return out.expect(names);
    }

    public String get(String name) {
        String v = values.get(name);
        assertTrue(v != null, "no line " + name + " in " + values);
        return v;
    }

    public boolean has(String name) {
        return values.containsKey(name);
    }

    public double[] numbers(String name, int count) {
        String[] parts = get(name).split(" ", -1);
        assertEquals(count, parts.length, name + " numbers separated by single spaces: " + values);
        double[] out = new double[count];
        for (int i = 0; i < count; i++) {
            out[i] = Double.parseDouble(parts[i]);
        }
        return out;
    }

    public double number(String name) {
        return numbers(name, 1)[0];
    }

    public long time() {
        return Long.parseLong(get("time"));
    }

    /** IDs separated by single spaces; "none" is the empty list. */
    public List<String> ids(String name) {
        String v = get(name);
        return v.equals("none") ? List.of() : List.of(v.split(" ", -1));
    }
}
