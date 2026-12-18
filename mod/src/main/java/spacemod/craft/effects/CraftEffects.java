package spacemod.craft.effects;

import java.util.ArrayList;
import java.util.List;
import spacemod.craft.CraftDesign;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;

/** Minecraft-independent mapping from synchronized flight state to craft-local effect emitters. */
public final class CraftEffects {
    public record EffectEmitter(String name, Vec origin, Vec direction) {}

    public record EffectState(boolean mainExhaust, List<EffectEmitter> directional) {}

    public static final EffectEmitter MAIN_EXHAUST =
            new EffectEmitter("main", new Vec(CraftDesign.CENTRE.x(), 2.5, -0.5), new Vec(0, 0, -1));

    private static final Vec PITCH_UP = new Vec(CraftDesign.CENTRE.x(), CraftDesign.HEIGHT - 0.5, CraftDesign.CENTRE.z());
    private static final Vec PITCH_DOWN = new Vec(CraftDesign.CENTRE.x(), 0.5, CraftDesign.CENTRE.z());
    private static final Vec YAW_LEFT = new Vec(-0.5, 2.5, CraftDesign.CENTRE.z());
    private static final Vec YAW_RIGHT = new Vec(CraftDesign.WIDTH - 0.5, 2.5, CraftDesign.CENTRE.z());
    private static final Vec ROLL_TOP = new Vec(CraftDesign.CENTRE.x(), CraftDesign.HEIGHT - 0.5, CraftDesign.CENTRE.z());
    private static final Vec ROLL_BOTTOM = new Vec(CraftDesign.CENTRE.x(), 0.5, CraftDesign.CENTRE.z());

    public static EffectState from(boolean thrusting, Vec steering) {
        if (steering == null) {
            steering = Vec.ZERO;
        }
        List<EffectEmitter> emitters = new ArrayList<>(6);
        if (steering.x() > 0) {
            emitters.add(new EffectEmitter("pitch_down", PITCH_DOWN, new Vec(0, -1, 0)));
        } else if (steering.x() < 0) {
            emitters.add(new EffectEmitter("pitch_up", PITCH_UP, new Vec(0, 1, 0)));
        }
        if (steering.y() > 0) {
            emitters.add(new EffectEmitter("yaw_left", YAW_LEFT, new Vec(-1, 0, 0)));
        } else if (steering.y() < 0) {
            emitters.add(new EffectEmitter("yaw_right", YAW_RIGHT, new Vec(1, 0, 0)));
        }
        if (steering.z() > 0) {
            emitters.add(new EffectEmitter("roll_left", YAW_LEFT, new Vec(-1, 0, 0)));
        } else if (steering.z() < 0) {
            emitters.add(new EffectEmitter("roll_right", YAW_RIGHT, new Vec(1, 0, 0)));
        }
        return new EffectState(thrusting, List.copyOf(emitters));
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
