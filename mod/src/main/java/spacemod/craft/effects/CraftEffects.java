package spacemod.craft.effects;

import java.util.ArrayList;
import java.util.List;
import spacemod.craft.CraftDesign;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;

/**
 * Minecraft-independent mapping from synchronized flight state to craft-local effect emitters.
 * Origins are in design coordinates (low corner of the craft), directions are where the gas goes.
 *
 * <p>Each rotation command fires a couple: two jets whose pushes cancel and whose torques add, so
 * the jets seen are the ones that would turn the craft that way. Positive steering is a
 * right-handed turn about craft-local +x (nose down), +y (nose to the left, +x) and +z (left side
 * up). Pitch jets are at nose and tail, on top and bottom; yaw jets at nose and tail, on the
 * sides; roll jets amidships, near the side edges of the top and bottom.
 */
public final class CraftEffects {
    public record EffectEmitter(String name, Vec origin, Vec direction) {}

    public record EffectState(boolean mainExhaust, List<EffectEmitter> directional) {}

    public static final EffectEmitter MAIN_EXHAUST =
            new EffectEmitter("main", new Vec(CraftDesign.CENTRE.x(), 2.5, -0.5), new Vec(0, 0, -1));

    /** How far a jet's nozzle exit stands off the hull face it is mounted on. */
    public static final double JET_STANDOFF = 0.22;

    private static final Vec UP = new Vec(0, 1, 0);
    private static final Vec DOWN = new Vec(0, -1, 0);
    private static final Vec LEFT = new Vec(1, 0, 0);
    private static final Vec RIGHT = new Vec(-1, 0, 0);

    private static final double TOP = CraftDesign.HEIGHT + JET_STANDOFF;
    private static final double BOTTOM = -JET_STANDOFF;
    private static final double LEFT_SIDE = CraftDesign.WIDTH + JET_STANDOFF;
    private static final double RIGHT_SIDE = -JET_STANDOFF;
    private static final double MID_X = CraftDesign.CENTRE.x();
    private static final double NOSE_Z = CraftDesign.LENGTH - 1.5;
    private static final double TAIL_Z = 1.5;
    private static final double MID_Z = CraftDesign.CENTRE.z();
    private static final double SIDE_Y = 1.5; // below the windows
    private static final double EDGE = 0.6;

    private static final List<EffectEmitter> PITCH_POSITIVE = List.of(
            jet("pitch+_nose", MID_X, TOP, NOSE_Z, UP),
            jet("pitch+_tail", MID_X, BOTTOM, TAIL_Z, DOWN));
    private static final List<EffectEmitter> PITCH_NEGATIVE = List.of(
            jet("pitch-_nose", MID_X, BOTTOM, NOSE_Z, DOWN),
            jet("pitch-_tail", MID_X, TOP, TAIL_Z, UP));
    private static final List<EffectEmitter> YAW_POSITIVE = List.of(
            jet("yaw+_nose", RIGHT_SIDE, SIDE_Y, NOSE_Z, RIGHT),
            jet("yaw+_tail", LEFT_SIDE, SIDE_Y, TAIL_Z, LEFT));
    private static final List<EffectEmitter> YAW_NEGATIVE = List.of(
            jet("yaw-_nose", LEFT_SIDE, SIDE_Y, NOSE_Z, LEFT),
            jet("yaw-_tail", RIGHT_SIDE, SIDE_Y, TAIL_Z, RIGHT));
    private static final List<EffectEmitter> ROLL_POSITIVE = List.of(
            jet("roll+_left", CraftDesign.WIDTH - EDGE, BOTTOM, MID_Z, DOWN),
            jet("roll+_right", EDGE, TOP, MID_Z, UP));
    private static final List<EffectEmitter> ROLL_NEGATIVE = List.of(
            jet("roll-_left", CraftDesign.WIDTH - EDGE, TOP, MID_Z, UP),
            jet("roll-_right", EDGE, BOTTOM, MID_Z, DOWN));

    private static EffectEmitter jet(String name, double x, double y, double z, Vec direction) {
        return new EffectEmitter(name, new Vec(x, y, z), direction);
    }

    /** Every jet the craft carries, firing or not. */
    public static List<EffectEmitter> allJets() {
        List<EffectEmitter> all = new ArrayList<>(12);
        List.of(PITCH_POSITIVE, PITCH_NEGATIVE, YAW_POSITIVE, YAW_NEGATIVE, ROLL_POSITIVE, ROLL_NEGATIVE)
                .forEach(all::addAll);
        return all;
    }

    public static EffectState from(boolean thrusting, Vec steering) {
        if (steering == null) {
            steering = Vec.ZERO;
        }
        List<EffectEmitter> emitters = new ArrayList<>(6);
        add(emitters, steering.x(), PITCH_POSITIVE, PITCH_NEGATIVE);
        add(emitters, steering.y(), YAW_POSITIVE, YAW_NEGATIVE);
        add(emitters, steering.z(), ROLL_POSITIVE, ROLL_NEGATIVE);
        return new EffectState(thrusting, List.copyOf(emitters));
    }

    private static void add(List<EffectEmitter> to, double rate,
                            List<EffectEmitter> positive, List<EffectEmitter> negative) {
        if (rate > 0) {
            to.addAll(positive);
        } else if (rate < 0) {
            to.addAll(negative);
        }
    }

    public static EffectEmitter transform(EffectEmitter emitter, CraftPose pose) {
        Vec direction = pose.rotation().apply(emitter.direction());
        double length = direction.length();
        Vec normalized = length > 0 && Double.isFinite(length)
                ? direction.scale(1.0 / length) : direction;
        return new EffectEmitter(emitter.name(), pose.toWorld(emitter.origin()), normalized);
    }

    private CraftEffects() {}
}
