package spacemod.craft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.craft.effects.CraftEffects;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

class CraftEffectsTest {
    @Test
    void mainExhaustUsesOnlyThrusting() {
        assertTrue(CraftEffects.from(true, Vec.ZERO).mainExhaust());
        assertFalse(CraftEffects.from(false, Vec.ZERO).mainExhaust());
    }

    @Test
    void allSteeringSignsMapToEmitters() {
        assertEmitter("pitch_down", new Vec(1, 0, 0));
        assertEmitter("pitch_up", new Vec(-1, 0, 0));
        assertEmitter("yaw_left", new Vec(0, 1, 0));
        assertEmitter("yaw_right", new Vec(0, -1, 0));
        assertEmitter("roll_left", new Vec(0, 0, 1));
        assertEmitter("roll_right", new Vec(0, 0, -1));
    }

    @Test
    void oppositeAndZeroSteeringProduceNoDirectionalEmitters() {
        CraftEffects.EffectState state = CraftEffects.from(false, Vec.ZERO);
        assertTrue(state.directional().isEmpty());
    }

    @Test
    void twoPosesTransformMainAndDirectionalEmittersTogether() {
        CraftPose identity = new CraftPose(new Vec(100, 200, -300), Quat.IDENTITY);
        CraftEffects.EffectEmitter main = CraftEffects.transform(CraftEffects.MAIN_EXHAUST, identity);
        assertClose(new Vec(100, 200.0, -307.0), main.origin());
        assertClose(new Vec(0, 0, -1), main.direction());

        CraftPose yaw = new CraftPose(new Vec(1000, -40, 500), Quat.ofYaw(90));
        CraftEffects.EffectEmitter transformed = CraftEffects.transform(CraftEffects.MAIN_EXHAUST, yaw);
        assertClose(new Vec(1007, -40.0, 500), transformed.origin());
        assertClose(new Vec(1, 0, 0), transformed.direction());
    }

    private static void assertEmitter(String name, Vec steering) {
        CraftEffects.EffectState state = CraftEffects.from(false, steering);
        assertEquals(List.of(name), state.directional().stream().map(CraftEffects.EffectEmitter::name).toList());
    }

    private static void assertClose(Vec expected, Vec actual) {
        assertTrue(expected.sub(actual).length() < 1e-9,
                () -> "expected " + expected + " but got " + actual);
    }
}
