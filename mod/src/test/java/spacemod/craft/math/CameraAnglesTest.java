package spacemod.craft.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CameraAnglesTest {
    private static final Vec X = new Vec(1, 0, 0);
    private static final Vec Y = new Vec(0, 1, 0);
    private static final Vec Z = new Vec(0, 0, 1);

    private static final List<Quat> CRAFT = List.of(
            Quat.IDENTITY,
            Quat.ofYaw(137),
            Quat.about(Z, 0.7),
            Quat.about(Z, Math.PI),
            Quat.about(X, Math.PI / 2),
            Quat.ofYaw(-40).mul(Quat.about(X, 0.5)).mul(Quat.about(Z, 2.1)));

    /** The camera rotation that is wanted: the craft's, then the look within the craft. */
    private static Quat wanted(Quat craft, float yaw, float pitch) {
        return craft
                .mul(Quat.about(Y, Math.PI - Math.toRadians(yaw)))
                .mul(Quat.about(X, -Math.toRadians(pitch)));
    }

    @Test
    void aLevelCraftLeavesTheLookUnchanged() {
        CameraAngles a = CameraAngles.of(Quat.IDENTITY, 40, 25);
        assertEquals(40, a.yaw(), 1e-3);
        assertEquals(25, a.pitch(), 1e-3);
        assertEquals(0, a.roll(), 1e-3);
    }

    @Test
    void aRolledCraftRollsTheView() {
        CameraAngles a = CameraAngles.of(Quat.about(Z, Math.toRadians(30)), 0, 0);
        assertEquals(30, Math.abs(a.roll()), 1e-3);
        assertEquals(0, a.pitch(), 1e-3);
    }

    @Test
    void theAnglesReproduceTheWantedRotation() {
        for (Quat craft : CRAFT) {
            for (float yaw = -180; yaw <= 180; yaw += 7.5f) {
                for (float pitch = -90; pitch <= 90; pitch += 7.5f) {
                    double error = wanted(craft, yaw, pitch).angleTo(CameraAngles.of(craft, yaw, pitch).rotation());
                    assertTrue(Math.toDegrees(error) < 0.01,
                            craft + " yaw " + yaw + " pitch " + pitch + " off by " + Math.toDegrees(error));
                }
            }
        }
    }

    @Test
    void lookingStraightUpOrDownDoesNotShake() {
        for (Quat craft : CRAFT) {
            for (float pitch : new float[] {90, -90}) {
                Quat previous = CameraAngles.of(craft, 0, pitch).rotation();
                for (int i = 1; i <= 3600; i++) {
                    Quat now = CameraAngles.of(craft, i * 0.1f, pitch).rotation();
                    assertTrue(Math.toDegrees(previous.angleTo(now)) < 0.15, craft + " " + pitch + " step " + i);
                    previous = now;
                }
            }
        }
    }

    @Test
    void aCameraThatARollingCraftCarriesThroughVerticalDoesNotFlip() {
        // Looking along the craft's left while it rolls takes the world look through both poles.
        for (float yaw : new float[] {-90, 90}) {
            Quat previous = CameraAngles.of(Quat.IDENTITY, yaw, 0).rotation();
            for (int i = 1; i <= 7200; i++) {
                Quat craft = Quat.about(Z, Math.toRadians(i * 0.05));
                Quat now = CameraAngles.of(craft, yaw, 0).rotation();
                assertTrue(Math.toDegrees(previous.angleTo(now)) < 0.1, yaw + " step " + i);
                previous = now;
            }
        }
    }
}
