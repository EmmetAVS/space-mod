package region02.math;

import java.util.ArrayList;
import java.util.List;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/**
 * Spec R5's scenarios. Positions are relative to a circular equatorial reference orbit about the
 * Earth, 400 km up, in {@link Lvlh} coordinates: x radial (native x), y along the track (native −z),
 * z across it (native y). Offsets in metres, velocities in m/s relative to the turning frame.
 */
public final class Scenarios {
    public static final List<String> NAMES = List.of("approach", "rejoin", "rejoin-through", "oscillate",
            "oscillate-wide", "swarm", "chain", "flyby", "depart", "depart-scripted");

    public static final double ALTITUDE = 400_000;

    /** A craft at the start. {@code yaw} is its Minecraft yaw: 0 has the nose along native +z. */
    public record Craft(Vector3 offset, Vector3 velocity, double yaw) {}

    public sealed interface Action {
        /** Seconds of universe time after the start. */
        double at();
    }

    /** Sets the craft's velocity relative to the turning frame, where it is. */
    public record Kick(double at, int craft, Vector3 velocity) implements Action {}

    /** The craft's pilot turns it by {@code degrees} of yaw at the flight controls' 45°/s. */
    public record Turn(double at, int craft, double degrees) implements Action {}

    /** The craft's pilot burns at {@code throttle} along its nose. */
    public record Burn(double at, int craft, double seconds, double throttle) implements Action {}

    /**
     * @param seconds how long the scenario takes to show what it is for
     * @param projectedOn whether it is meant to be run with the projected-motion criterion on as well
     */
    public record Scenario(String name, List<Craft> craft, List<Action> actions, double seconds,
            boolean projectedOn) {}

    public static AstroState reference(long t) {
        Body earth = Bodies.CATALOG.body(BodyCatalog.EARTH);
        return new AstroState(earth.id(), t, Placement.circular(earth, ALTITUDE, 0));
    }

    /** Each craft's state at {@code t}, the start. {@code altitudeOffset} separates unrelated runs. */
    public static List<AstroState> states(Scenario scenario, AstroState reference) {
        return scenario.craft.stream().map(c -> Lvlh.state(reference, c.offset, c.velocity)).toList();
    }

    public static Scenario of(String name) {
        AstroState reference = reference(0);
        double n = Lvlh.rate(reference);
        return switch (name) {
            // Two craft alone in their regions close at about 2 m/s from 600 m and pass 35 m apart.
            case "approach" -> scenario(name, List.of(still(0, 0, 0),
                    aimed(new Vector3(35, -600, 0), new Vector3(35, 0, 0), 300, n)), List.of(), 500);
            // Together, apart (a split) and back the same way (a merge), by kicks.
            case "rejoin" -> scenario(name, List.of(still(0, 0, 0), still(0, -100, 0)), List.of(
                    new Kick(5, 1, v(0, -6, 0)), new Kick(50, 1, v(0, 6, 0)), new Kick(82, 1, v(0, 0, 0))), 100);
            // Together, apart behind, then round at 300 m to come back from ahead: the merge finds the
            // two regions' contents on the wrong sides of each other, the largest mismatch.
            case "rejoin-through" -> scenario(name, List.of(still(0, 0, 0), still(0, -100, 0)), List.of(
                    new Kick(5, 1, v(0, -6, 0)), new Kick(45, 1, v(10, 0, 0)), new Kick(75, 1, v(0, 15, 0)),
                    new Kick(115, 1, v(-10, 0, 0)), new Kick(145, 1, v(0, -8, 0)), new Kick(160, 1, v(0, 0, 0))), 175);
            // Across the merge thresholds five times, never beyond the split thresholds.
            case "oscillate" -> scenario(name, List.of(still(0, 0, 0), moving(v(0, -230, 0), v(0, 2, 0))), List.of(
                    new Kick(30, 1, v(0, -2, 0)), new Kick(60, 1, v(0, 2, 0)), new Kick(90, 1, v(0, -2, 0)),
                    new Kick(120, 1, v(0, 2, 0)), new Kick(150, 1, v(0, 0, 0))), 170);
            // Across both thresholds each time: three merges and three splits.
            case "oscillate-wide" -> scenario(name, List.of(still(0, 0, 0), moving(v(0, -360, 0), v(0, 4, 0))),
                    List.of(new Kick(50, 1, v(0, -4, 0)), new Kick(100, 1, v(0, 4, 0)),
                            new Kick(150, 1, v(0, -4, 0)), new Kick(200, 1, v(0, 4, 0)),
                            new Kick(250, 1, v(0, -4, 0)), new Kick(300, 1, v(0, 0, 0))), 310);
            // Four craft on the two horizontal axes, in point-symmetric pairs so that two pairs cross
            // the merge thresholds in the same tick.
            case "swarm" -> scenario(name, List.of(moving(v(0, 250, 0), v(0, -2, 0)),
                    moving(v(0, -250, 0), v(0, 2, 0)), moving(v(250, 0, 0), v(-2, 0, 0)),
                    moving(v(-250, 0, 0), v(2, 0, 0))),
                    List.of(new Kick(80, 0, v(0, 0, 0)), new Kick(80, 1, v(0, 0, 0)),
                            new Kick(80, 2, v(0, 0, 0)), new Kick(80, 3, v(0, 0, 0))), 100);
            // A, B, C in a line; A–C never within the split thresholds; then B leaves radially.
            case "chain" -> scenario(name, List.of(moving(v(0, -250, 0), v(0, 1.5, 0)), still(0, 0, 0),
                    moving(v(0, 250, 0), v(0, -1.5, 0))),
                    List.of(new Kick(50, 0, v(0, 0, 0)), new Kick(50, 2, v(0, 0, 0)),
                            new Kick(70, 1, v(3, 0, 0))), 200);
            case "flyby" -> new Scenario(name, List.of(still(0, 0, 0),
                    aimed(new Vector3(50, -600, 0), new Vector3(50, 0, 0), 12, n)), List.of(), 30, true);
            // B leaves a merged region under thrust and comes back. Its nose starts pointing away from A.
            case "depart", "depart-scripted" -> scenario(name, List.of(still(0, 0, 0),
                    new Craft(v(0, -80, 0), Vector3.ZERO, 0)),
                    name.equals("depart") ? List.of() : List.of(
                            new Burn(5, 1, 2, 0.25), new Turn(42, 1, 180), new Burn(50, 1, 4, 0.25),
                            new Turn(98, 1, 180), new Burn(106, 1, 2, 0.25)),
                    name.equals("depart") ? 300 : 130);
            default -> throw new IllegalArgumentException("unknown scenario: " + name);
        };
    }

    private static Scenario scenario(String name, List<Craft> craft, List<Action> actions, double seconds) {
        return new Scenario(name, craft, actions, seconds, false);
    }

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private static Craft still(double x, double y, double z) {
        return new Craft(v(x, y, z), Vector3.ZERO, 0);
    }

    private static Craft moving(Vector3 offset, Vector3 velocity) {
        return new Craft(offset, velocity, 0);
    }

    /**
     * The craft at {@code from} with the velocity that brings it to {@code to} after {@code seconds}
     * under the linearized relative motion (Clohessy–Wiltshire) about a circular orbit of rate
     * {@code n}; the plane only.
     */
    static Craft aimed(Vector3 from, Vector3 to, double seconds, double n) {
        double s = Math.sin(n * seconds);
        double c = Math.cos(n * seconds);
        double x = to.x() - (4 - 3 * c) * from.x();
        double y = to.y() - from.y() - 6 * (s - n * seconds) * from.x();
        double a = s / n;
        double b = 2 * (1 - c) / n;
        double d = -b;
        double e = (4 * s - 3 * n * seconds) / n;
        double det = a * e - b * d;
        return new Craft(from, new Vector3((x * e - b * y) / det, (a * y - d * x) / det, 0), 0);
    }

    /** All scenario names with a state list, for tables. */
    public static List<Scenario> all() {
        List<Scenario> out = new ArrayList<>();
        NAMES.forEach(name -> out.add(of(name)));
        return out;
    }
}
