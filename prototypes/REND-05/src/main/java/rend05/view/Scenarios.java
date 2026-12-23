package rend05.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import region02.math.DecisionSimulator;
import region02.math.Lvlh;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

/**
 * Spec R4's scenarios. Offsets (m) and velocities (m/s) are in coordinates that turn with a circular
 * equatorial orbit 400 km up: x radially outwards (native x), y along the track (native −z), z across
 * it (native y). Craft 0 is the viewer's, on that orbit.
 */
public final class Scenarios {
    public static final List<String> NAMES = List.of("slow", "edge", "pass-50", "pass-300", "pass-3000",
            "pass-15000", "burn", "crowd", "unloaded");

    /** The yaw that puts a craft's nose along the track. */
    public static final double ALONG_TRACK_YAW = 180;

    /** @param entity false for a craft that the server holds only as a record, with no loaded entity */
    public record Craft(Vector3 offset, Vector3 velocity, double yaw, boolean entity) {}

    public sealed interface Action {
        /** Seconds of universe time after the start. */
        double at();

        int craft();
    }

    /** Sets the craft's velocity relative to the turning frame, where it is. */
    public record Kick(double at, int craft, Vector3 velocity) implements Action {}

    /** The craft turns by {@code degrees} of yaw at the flight controls' 45°/s. */
    public record Turn(double at, int craft, double degrees) implements Action {}

    /** The craft burns at {@code throttle} along its nose. */
    public record Burn(double at, int craft, double seconds, double throttle) implements Action {}

    public record Destroy(double at, int craft) implements Action {}

    /**
     * @param seconds how long it takes to show what it is for
     * @param watched the craft the viewer should look at
     * @param passAt when the passing craft is nearest, s, or a negative value
     */
    public record Scenario(String name, List<Craft> craft, List<Action> actions, double seconds, int watched,
            double passAt) {}

    public static AstroState reference(long t) {
        return region02.math.Scenarios.reference(t);
    }

    public static List<AstroState> states(Scenario scenario, long t0) {
        AstroState reference = reference(t0);
        return scenario.craft().stream().map(c -> Lvlh.state(reference, c.offset(), c.velocity())).toList();
    }

    public static Scenario of(String name) {
        return switch (name) {
            // In one region: in from beyond entity range at 5 m/s to about 65 m, a stop, and out again.
            case "slow" -> new Scenario(name, List.of(viewer(), still(0, 185, 0)), List.of(
                    new Kick(3, 1, v(0, -5, 0)), new Kick(27, 1, v(0, 0, 0)), new Kick(32, 1, v(0, 5, 0)),
                    new Kick(56, 1, v(0, 0, 0))), 60, 1, -1);
            // Back and forth between 130 and 180 m, across the edge of entity range eight times.
            case "edge" -> new Scenario(name, List.of(viewer(), still(0, 180, 0)), edge(), 55, 1, -1);
            case "pass-50" -> pass(name, v(50, 0, 0), v(0, -50, 0), 40, 70, true);
            case "pass-300" -> pass(name, v(100, 0, 0), v(0, -300, 0), 20, 36, true);
            case "pass-3000" -> pass(name, v(500, 0, 0), v(0, -3000, 0), 8, 16, true);
            // The opposite orbit: nearly twice the orbital speed.
            case "pass-15000" -> pass(name, v(1000, 0, 0), v(0, -2 * speed(), 0), 6, 12, true);
            case "unloaded" -> pass(name, v(100, 0, 0), v(0, -300, 0), 20, 36, false);
            // A craft 1.5 km ahead turns a quarter and burns, turns again and burns again.
            case "burn" -> new Scenario(name, List.of(viewer(), still(0, 1500, 0)), List.of(
                    new Turn(3, 1, 90), new Burn(6, 1, 4, 0.25), new Turn(14, 1, 90), new Burn(17, 1, 4, 0.25)),
                    26, 1, -1);
            case "crowd" -> crowd();
            default -> throw new IllegalArgumentException("unknown scenario: " + name);
        };
    }

    private static List<Action> edge() {
        List<Action> out = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            out.add(new Kick(2 + 6.25 * i, 1, v(0, i % 2 == 0 ? -8 : 8, 0)));
        }
        out.add(new Kick(52, 1, v(0, 0, 0)));
        return out;
    }

    private static Scenario crowd() {
        List<Craft> craft = new ArrayList<>();
        craft.add(viewer());
        craft.add(pass("crowd", v(100, 0, 0), v(0, -300, 0), 15, 30, true).craft().get(1));
        Random random = new Random(5);
        for (int i = 0; i < 20; i++) {
            // 1 to 50 km, spread evenly over the logarithm, ahead and to the sides.
            double distance = 1_000 * Math.pow(50, i / 19.0);
            double bearing = Math.toRadians(random.nextDouble() * 120 - 60);
            double elevation = Math.toRadians(random.nextDouble() * 20 - 4);
            craft.add(new Craft(v(distance * Math.sin(elevation),
                    distance * Math.cos(elevation) * Math.cos(bearing),
                    distance * Math.cos(elevation) * Math.sin(bearing)), Vector3.ZERO, ALONG_TRACK_YAW, false));
        }
        // One of them is destroyed while it is drawn from its state.
        return new Scenario("crowd", craft, List.of(new Destroy(20, 5)), 30, 1, 15);
    }

    private static double speed() {
        return reference(0).state().velocity().norm();
    }

    private static Craft viewer() {
        return new Craft(Vector3.ZERO, Vector3.ZERO, ALONG_TRACK_YAW, true);
    }

    private static Craft still(double x, double y, double z) {
        return new Craft(v(x, y, z), Vector3.ZERO, ALONG_TRACK_YAW, true);
    }

    /**
     * A craft that at {@code passAt} seconds is at {@code miss} from the viewer's with about
     * {@code velocity} relative to it: aimed on the real orbits, since the straight line is far out for
     * a long approach.
     */
    private static Scenario pass(String name, Vector3 miss, Vector3 velocity, double passAt, double seconds,
            boolean entity) {
        AstroState start = reference(0);
        long t = Math.round(passAt * 1e6);
        AstroState then = coast(start, t);
        Vector3 offset = miss.minus(velocity.scale(passAt));
        for (int i = 0; i < 6; i++) {
            AstroState other = coast(Lvlh.state(start, offset, velocity), t);
            offset = offset.minus(Lvlh.of(then, other).offset().minus(miss));
        }
        return new Scenario(name, List.of(viewer(), new Craft(offset, velocity, ALONG_TRACK_YAW, entity)), List.of(),
                seconds, 1, passAt);
    }

    private static AstroState coast(AstroState from, long t) {
        return Coast.at(from, t).orElseThrow(() -> new IllegalStateException("no state at " + t));
    }

    /** A craft's state after a scripted kick at {@code at}, in a scenario started at {@code t0}. */
    public static AstroState kicked(AstroState state, long t0, Vector3 velocity) {
        return DecisionSimulator.kicked(state, t0, velocity);
    }

    /** The surface of the body the scenarios are about, for comments and checks. */
    public static double bodyRadius() {
        return Bodies.CATALOG.body(BodyCatalog.EARTH).radius();
    }

    private static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    private Scenarios() {}
}
