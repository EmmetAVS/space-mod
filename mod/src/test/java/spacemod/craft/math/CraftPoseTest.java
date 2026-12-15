package spacemod.craft.math;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import spacemod.craft.CraftDesign;

class CraftPoseTest {
    private static final Vec P = new Vec(100, 64, -30);

    static void assertVec(Vec expected, Vec actual) {
        assertEquals(0, expected.sub(actual).length(), 1e-9, () -> expected + " != " + actual);
    }

    /** Where the point {@code ahead} blocks towards the nose of the centre is. */
    private static Vec nose(Quat rotation) {
        return new CraftPose(P, rotation).toWorld(CraftDesign.CENTRE.add(new Vec(0, 0, 1))).sub(P);
    }

    @Test
    void centreIsAtThePositionHoweverTurned() {
        Quat q = Quat.ofYaw(33).mul(Quat.about(new Vec(1, 0, 0), 1.1));
        assertVec(P, new CraftPose(P, q).toWorld(CraftDesign.CENTRE));
    }

    @Test
    void yawFollowsMinecraftDegrees() {
        assertVec(new Vec(0, 0, 1), nose(Quat.ofYaw(0)));
        assertVec(new Vec(-1, 0, 0), nose(Quat.ofYaw(90)));
        assertVec(new Vec(0, 0, -1), nose(Quat.ofYaw(180)));
        assertVec(new Vec(1, 0, 0), nose(Quat.ofYaw(-90)));
        for (double yaw = -170; yaw < 180; yaw += 17) {
            assertVec(Vec.look(yaw, 0), nose(Quat.ofYaw(yaw)));
        }
    }

    @Test
    void localAndWorldAreInverse() {
        Vec[] points = {Vec.ZERO, new Vec(7, 5, 13), new Vec(3.5, 2.5, 10.5), new Vec(-2, 9, 1)};
        for (double a = 0; a < 6.2; a += 0.7) {
            Quat q = Quat.ofYaw(a * 50)
                    .mul(Quat.about(new Vec(1, 0, 0), a))
                    .mul(Quat.about(new Vec(0, 0, 1), 2 * a));
            CraftPose pose = new CraftPose(P, q);
            for (Vec p : points) {
                assertVec(p, pose.toLocal(pose.toWorld(p)));
                assertEquals(p.sub(CraftDesign.CENTRE).length(), pose.toWorld(p).sub(P).length(), 1e-9);
            }
        }
    }

    @Test
    void rolledOverPutsTheFloorOnTop() {
        CraftPose pose = new CraftPose(P, Quat.about(new Vec(0, 0, 1), Math.PI));
        assertVec(P.add(new Vec(0, 2.5, 0)), pose.toWorld(new Vec(3.5, 0, 6.5)));
    }
}
