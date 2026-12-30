package world01.math;

import java.util.ArrayList;
import java.util.List;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;
import world01.math.Rule.Side;

/** The scenarios of spec R5: where craft start, who sits in them, and what flies them on the surface. */
public final class Scenarios {
    /** How a craft flies until it has come down from space; after that it always brakes and hovers. */
    public enum Leg { RISE, LEVEL, DOWN }

    /**
     * @param groups craft that cross together, by group, as they are when the clock starts, near x 0, z 0
     * @param seat the craft, counted through all groups, each player sits in; -1 to stand on the ground
     * @param crossings the crossings that should come, U or D for each group's
     * @param after seconds from the last of them to the end
     */
    public record Plan(String name, double speed, Side side, Leg leg, List<List<SurfaceState>> groups,
            List<Integer> seat, String crossings, double after) {
        public int craft() {
            return groups.stream().mapToInt(List::size).sum();
        }
    }

    public static final List<String> NAMES = List.of("up", "down", "loop", "slanted-up", "slanted-down", "early",
            "apart-up", "apart-down", "ground", "together", "climb", "orbit", "orbit-together", "still");
    /** Height above the ground in which craft hover after coming down. */
    public static final double HOVER = 100;
    private static final double GRAVITY = 9.8;
    /** Second craft of a pair: 30 m away and turned to face the first. */
    private static final Vector3 BESIDE = new Vector3(10, 1, Math.sqrt(900 - 101));
    /** Tilted a little, so that a turned craft after a crossing would show. */
    private static final Quat FIRST = Quat.about(new Vec(1, 0, 0), Math.toRadians(-8));
    private static final Quat SECOND = Quat.ofYaw(160).mul(Quat.about(new Vec(0, 0, 1), Math.toRadians(5)));

    public static double defaultSpeed(String name) {
        return switch (name) {
            case "up", "down", "apart-up", "apart-down" -> 50;
            case "loop", "ground" -> 200;
            case "together" -> 100;
            case "early" -> 200;
            case "climb", "orbit", "orbit-together" -> 550;
            case "still" -> 5;
            default -> 250;
        };
    }

    /** @param ground height above sea level of the terrain at x 0, z 0 */
    public static Plan of(String name, double speed, double ground) {
        List<Integer> each = List.of(0, 1);
        double low = Math.max(ground + 60, 3000 - 12 * speed);
        // Just under 150 m/s along the ground: at exactly 150 a craft never goes down, by RMAP-5's rule.
        double along = 149.5 / 250 * speed;
        double climb = Math.sqrt(speed * speed - along * along);
        return switch (name) {
            case "up" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(pair(low, 0, speed, 0)), each, "U", 10);
            case "down" -> new Plan(name, speed, Side.SPACE, Leg.DOWN, List.of(falling(speed, 0,
                    fromRest(speed, 12))), each, "D", 24);
            case "loop" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(pair(low, 0, speed, 0)), each,
                    "UD", 24);
            case "slanted-up" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(pair(
                    3000 - 12 * climb, -12 * along, climb, along)), each, "U", 10);
            case "slanted-down" -> new Plan(name, speed, Side.SPACE, Leg.DOWN, List.of(falling(climb, along, 12)),
                    each, "D", 24);
            case "early" -> new Plan(name, speed, Side.SURFACE, Leg.LEVEL, List.of(pair(450, 0, 0, 100)), each,
                    "U", 6);
            case "apart-up" -> {
                List<SurfaceState> both = pair(low + 3 * speed, 0, speed, 0);
                yield new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(List.of(both.get(0)),
                        List.of(moved(both.get(1), -3 * speed))), each, "UU", 10);
            }
            case "apart-down" -> new Plan(name, speed, Side.SPACE, Leg.DOWN, List.of(
                    List.of(falling(speed, 0, fromRest(speed, 9)).get(0)),
                    List.of(falling(speed, 0, fromRest(speed, 9) + 3).get(1))), each, "DD", 24);
            case "ground" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(List.of(new SurfaceState(
                    new Vector3(0, ground + 40 + Site.SEA_LEVEL, 0), Vector3.ZERO, FIRST))), List.of(0, -1), "UD", 26);
            case "together" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(List.of(
                    pair(low, 0, speed, 0).get(0))), List.of(0, 0), "UD", 26);
            // Faster than spec R2 asks for: high enough to see the surface's sky give way to space, 18 km.
            case "climb" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(pair(ground + 60, 0, 0, 0)), each,
                    "U", 55);
            // On to a high orbit, by Ascent.
            case "orbit" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(pair(ground + 60, 0, 0, 0)), each,
                    "U", 158);
            case "orbit-together" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(List.of(
                    pair(ground + 60, 0, 0, 0).get(0))), List.of(0, 0), "U", 158);
            // Held just under 3 km until it starts, then goes over the line; the session holds it there.
            case "still" -> new Plan(name, speed, Side.SURFACE, Leg.RISE, List.of(pair(2998, 0, 0, 0)), each, "U", 18);
            default -> throw new IllegalArgumentException("no scenario " + name);
        };
    }

    private static List<SurfaceState> pair(double height, double x, double climb, double along) {
        Vector3 at = new Vector3(x, height + Site.SEA_LEVEL, 0);
        Vector3 v = new Vector3(along, climb, 0);
        return List.of(new SurfaceState(at, v, FIRST), new SurfaceState(at.plus(BESIDE), v, SECOND));
    }

    private static SurfaceState moved(SurfaceState craft, double up) {
        return new SurfaceState(craft.position().plus(new Vector3(0, up, 0)), craft.velocity(), craft.rotation());
    }

    /** At most {@code seconds}, and no longer than a fall from rest takes to {@code speed}: it would start below. */
    private static double fromRest(double speed, double seconds) {
        return Math.min(seconds, speed / GRAVITY);
    }

    /** A pair that reaches 2.5 km {@code seconds} later, falling at {@code speed}. */
    private static List<SurfaceState> falling(double speed, double along, double seconds) {
        double climb = -speed + GRAVITY * seconds;
        double height = 2500 - climb * seconds + GRAVITY * seconds * seconds / 2;
        return pair(height, -along * seconds, climb, along);
    }

    // Flying on the surface.

    private static final double CLIMB_ACCELERATION = 50;
    private static final double ALONG_ACCELERATION = 10;
    private static final double BRAKING = 13;

    /** The next velocity of a craft on its way to its crossing. */
    public static Vector3 next(Leg leg, double speed, Vector3 v, double dt) {
        return switch (leg) {
            case RISE -> new Vector3(v.x(), Math.min(speed, v.y() + CLIMB_ACCELERATION * dt), v.z());
            case LEVEL -> new Vector3(Math.min(speed, v.x() + ALONG_ACCELERATION * dt), 0, 0);
            case DOWN -> v;
        };
    }

    /** The deceleration that stops a craft falling at {@code fall} in {@code distance}, but at least the usual. */
    public static double braking(double fall, double distance) {
        return Math.max(BRAKING, 1.03 * fall * fall / (2 * Math.max(distance, 1)));
    }

    /** The next velocity of a craft that has come down: down to {@code distance} below it, and stop there. */
    public static Vector3 land(double distance, double braking, Vector3 v, double dt) {
        double fall;
        if (distance <= 0) {
            fall = 0;
        } else {
            fall = Math.min(Math.sqrt(2 * braking * distance), distance / dt);
            if (v.y() > -fall) {
                fall = Math.min(fall, Math.max(0, -v.y() + ALONG_ACCELERATION * dt));
            }
        }
        double along = Math.hypot(v.x(), v.z());
        double keep = along == 0 ? 0 : Math.max(0, along - ALONG_ACCELERATION * dt) / along;
        return new Vector3(v.x() * keep, -fall, v.z() * keep);
    }

    /** All plans the checks run: each scenario, and those with two speeds twice. */
    public static List<String> checks() {
        List<String> out = new ArrayList<>(List.of("up:50", "up:250", "down:50", "down:250"));
        for (String name : NAMES) {
            if (!name.equals("up") && !name.equals("down") && !name.equals("still")) {
                out.add(name + ":" + (int) defaultSpeed(name));
            }
        }
        return out;
    }

    private Scenarios() {}
}
