package rend05;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import rend05.view.Coast;
import rend05.view.Scenarios;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/** What each scenario does, computed from its orbits. */
class ScenariosTest {
    private record Closest(double distance, double speed, double at, double farthest, int entityCrossings) {}

    private static Closest closest(Scenarios.Scenario scenario) {
        long t0 = 0;
        AstroState viewer = Scenarios.states(scenario, t0).get(0);
        AstroState other = Scenarios.states(scenario, t0).get(1);
        double best = Double.MAX_VALUE;
        double speed = 0;
        double at = 0;
        double farthest = 0;
        int crossings = 0;
        boolean inside = false;
        boolean first = true;
        int next = 0;
        var kicks = scenario.actions().stream().filter(a -> a instanceof Scenarios.Kick && a.craft() == 1)
                .map(a -> (Scenarios.Kick) a).toList();
        for (long t = 0; t <= scenario.seconds() * 1e6; t += 10_000) {
            while (next < kicks.size() && kicks.get(next).at() * 1e6 <= t) {
                other = Scenarios.kicked(Coast.at(other, t).orElseThrow(), t0, kicks.get(next++).velocity());
            }
            AstroState v = Coast.at(viewer, t).orElseThrow();
            AstroState o = Coast.at(other, t).orElseThrow();
            Vector3 d = o.state().position().minus(v.state().position());
            double distance = d.norm();
            farthest = Math.max(farthest, distance);
            // The tracker asks for horizontal distance: native x and z, astronomical x and y.
            double across = Math.hypot(d.x(), d.y());
            boolean now = inside ? across <= 160 : across < 144;
            if (!first && now != inside) {
                crossings++;
            }
            inside = now;
            first = false;
            if (distance < best) {
                best = distance;
                speed = o.state().velocity().minus(v.state().velocity()).norm();
                at = t / 1e6;
            }
        }
        return new Closest(best, speed, at, farthest, crossings);
    }

    @Test
    void everyScenarioDoesWhatItsRowSays() {
        for (String name : Scenarios.NAMES) {
            Scenarios.Scenario scenario = Scenarios.of(name);
            if (name.equals("burn")) {
                continue; // Its motion is flown, not scripted by kicks.
            }
            Closest c = closest(scenario);
            System.out.printf(Locale.ROOT,
                    "%-11s closest %7.1f m at %5.1f s, %8.1f m/s; farthest %7.0f m; %d entity hand-overs%n",
                    name, c.distance(), c.at(), c.speed(), c.farthest(), c.entityCrossings());
            switch (name) {
                case "slow" -> {
                    assertEquals(65, c.distance(), 5);
                    assertEquals(2, c.entityCrossings());
                }
                case "edge" -> {
                    assertEquals(8, c.entityCrossings());
                    assertTrue(c.farthest() < 192, "stays in one region");
                }
                case "pass-50" -> pass(c, 50, 50, 25);
                case "pass-300", "unloaded", "crowd" -> pass(c, 100, 300, name.equals("crowd") ? 15 : 20);
                case "pass-3000" -> pass(c, 500, 3000, 8);
                case "pass-15000" -> {
                    pass(c, 1000, 15_350, 6);
                    assertTrue(c.farthest() < 100_000, "within drawing range from the start");
                }
                default -> throw new AssertionError(name);
            }
        }
    }

    private static void pass(Closest c, double miss, double speed, double at) {
        assertEquals(miss, c.distance(), miss * 0.02);
        assertEquals(speed, c.speed(), speed * 0.02);
        assertEquals(at, c.at(), 0.1);
    }
}
