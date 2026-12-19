package region02.math;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import spacemod.frames.AstroState;

/** Writes {@code scenarios.md}: each scenario's starting values, and what the simulator says happens. */
public final class ScenarioTable {
    public static void main(String[] args) throws IOException {
        StringBuilder out = new StringBuilder("# Scenarios\n\nOffsets (m) and velocities (m/s) are relative to "
                + "a circular equatorial orbit 400 km above the Earth: x radial (native x), y along the track "
                + "(native −z), z across it (native y). Thresholds: merge 192/128 m, split 320/224 m.\n\n"
                + "| Scenario | Craft: offset; velocity | Scripted actions | Length s | Criterion | Merges and splits "
                + "(time s, craft moved) | Largest extent m | Closest A–B m (at s) |\n|---|---|---|---|---|---|---|---|\n");
        for (Scenarios.Scenario scenario : Scenarios.all()) {
            for (boolean projected : scenario.projectedOn() ? new boolean[] {false, true} : new boolean[] {false}) {
                DecisionSimulator.Outcome outcome = DecisionSimulator.run(scenario,
                        Thresholds.DEFAULT.withProjected(projected), 0);
                StringBuilder craft = new StringBuilder();
                for (AstroState state : Scenarios.states(scenario, Scenarios.reference(0))) {
                    Lvlh.Relative r = Lvlh.of(Scenarios.reference(0), state);
                    craft.append(String.format(Locale.ROOT, "(%.0f, %.0f, %.0f); (%.3f, %.3f, %.3f)<br>",
                            r.offset().x(), r.offset().y(), r.offset().z(), r.velocity().x(), r.velocity().y(),
                            r.velocity().z()));
                }
                StringBuilder events = new StringBuilder();
                outcome.events().forEach(e -> events.append(String.format(Locale.ROOT, "%s %.2f %s<br>", e.kind(),
                        e.seconds(), e.craft())));
                out.append(String.format(Locale.ROOT, "| %s | %s | %s | %.0f | %s | %s | %.0f | %.1f (%.1f) |\n",
                        scenario.name(), craft, scenario.actions().stream().map(Object::toString)
                                .map(s -> s.replace("Vector3", "").replace("|", "/"))
                                .reduce("", (a, b) -> a + b + "<br>"),
                        scenario.seconds(), projected ? "on" : "off", events, outcome.extent(), outcome.closest(),
                        outcome.closestAt()));
            }
        }
        Files.createDirectories(Path.of(args[0]));
        Files.writeString(Path.of(args[0]).resolve("scenarios.md"), out);
    }
}
