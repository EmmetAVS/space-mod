package spacemod.craft.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static spacemod.craft.math.CraftPoseTest.assertVec;

import org.junit.jupiter.api.Test;
import spacemod.craft.math.CraftMotion.Axis;

class CraftMotionTest {
    private static final Vec NOSE = new Vec(0, 0, 1);
    private static final Vec ROOF = new Vec(0, 1, 0);
    private static final Vec RIGHT = new Vec(-1, 0, 0);

    private static CraftMotion still(Quat rotation) {
        return CraftMotion.still(new CraftPose(new Vec(10, 20, 30), rotation));
    }

    /** The world direction of a craft axis after spinning a level craft for 90 degrees. */
    private static Vec after(Axis axis, double rate, Vec craftAxis) {
        return still(Quat.IDENTITY).withSpin(0, axis, rate).poseAt((long) (90 * 20 / Math.abs(rate)))
                .rotation().apply(craftAxis);
    }

    @Test
    void velocityIsBlocksPerSecond() {
        CraftMotion m = still(Quat.IDENTITY).withVelocity(0, new Vec(10, -2, 4));
        assertVec(new Vec(10, 20, 30), m.poseAt(0).position());
        assertVec(new Vec(20, 18, 34), m.poseAt(20).position());
        assertVec(new Vec(35, 15, 40), m.poseAt(50).position());
    }

    @Test
    void positiveYawIsNoseRight() {
        assertVec(RIGHT, after(Axis.YAW, 10, NOSE));
        assertVec(ROOF, after(Axis.YAW, 10, ROOF));
        assertVec(RIGHT.scale(-1), after(Axis.YAW, -10, NOSE));
    }

    @Test
    void positivePitchIsNoseDown() {
        assertVec(ROOF.scale(-1), after(Axis.PITCH, 10, NOSE));
        assertVec(NOSE, after(Axis.PITCH, 10, ROOF));
        assertVec(ROOF, after(Axis.PITCH, -10, NOSE));
    }

    @Test
    void positiveRollIsRightSideDown() {
        assertVec(ROOF.scale(-1), after(Axis.ROLL, 10, RIGHT));
        assertVec(NOSE, after(Axis.ROLL, 10, NOSE));
        assertVec(ROOF, after(Axis.ROLL, -10, RIGHT));
    }

    @Test
    void spinIsAboutTheCraftsAxisNotTheWorlds() {
        // Nose towards -x. Pitching must take the nose down, which a turn about world x would not.
        CraftMotion m = still(Quat.ofYaw(90)).withSpin(0, Axis.PITCH, 45);
        assertVec(new Vec(0, -1, 0), m.poseAt(40).rotation().apply(NOSE));
    }

    @Test
    void spinTurnsAboutTheCentre() {
        CraftMotion m = still(Quat.IDENTITY).withSpin(0, Axis.ROLL, 45);
        assertVec(new Vec(10, 20, 30), m.poseAt(137).position());
    }

    @Test
    void velocityAndSpinTogether() {
        CraftMotion m = still(Quat.IDENTITY).withVelocity(0, new Vec(0, 0, 5)).withSpin(0, Axis.YAW, 45);
        assertVec(new Vec(10, 20, 40), m.poseAt(40).position());
        assertVec(RIGHT, m.poseAt(40).rotation().apply(NOSE));
    }

    @Test
    void changingVelocityDoesNotJumpAndLeavesSpinRunning() {
        CraftMotion m = still(Quat.IDENTITY).withVelocity(0, new Vec(8, 0, 0)).withSpin(0, Axis.ROLL, 20);
        CraftMotion changed = m.withVelocity(73, new Vec(0, 3, 0));
        same(m.poseAt(73), changed.poseAt(0));
        assertEquals(0, m.poseAt(93).rotation().angleTo(changed.poseAt(20).rotation()), 1e-9);
        assertVec(m.poseAt(73).position().add(new Vec(0, 3, 0)), changed.poseAt(20).position());
    }

    @Test
    void changingSpinDoesNotJumpAndLeavesVelocityRunning() {
        CraftMotion m = still(Quat.ofYaw(20)).withVelocity(0, new Vec(8, 0, 0)).withSpin(0, Axis.YAW, 30);
        CraftMotion changed = m.withSpin(41, Axis.PITCH, -15);
        same(m.poseAt(41), changed.poseAt(0));
        assertVec(m.poseAt(61).position(), changed.poseAt(20).position());
    }

    @Test
    void stoppingKeepsThePose() {
        CraftMotion m = still(Quat.ofYaw(5)).withVelocity(0, new Vec(1, 2, 3)).withSpin(0, Axis.ROLL, 12);
        CraftMotion stopped = m.stopped(99);
        same(m.poseAt(99), stopped.poseAt(0));
        same(m.poseAt(99), stopped.poseAt(1000));
    }

    private static void same(CraftPose expected, CraftPose actual) {
        assertVec(expected.position(), actual.position());
        assertEquals(0, expected.rotation().angleTo(actual.rotation()), 1e-9);
    }
}
