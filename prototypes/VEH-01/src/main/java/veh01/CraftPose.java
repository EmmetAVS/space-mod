package veh01;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Where a craft is: position {@code P} of its reference point, rotation {@code q} from craft axes to
 * world axes, and the reference point {@code pRef} in local block coordinates. A local point
 * {@code p} is at {@code P + q(p - pRef)} (CORE-02 §7). Craft +z is forward (Minecraft yaw 0).
 */
public record CraftPose(Vector3dc position, Quaterniondc rotation, Vector3dc ref) {
    public Vector3d toWorld(double x, double y, double z) {
        return rotation.transform(new Vector3d(x, y, z).sub(ref)).add(position);
    }

    public Vector3d toWorld(Vector3dc local) {
        return toWorld(local.x(), local.y(), local.z());
    }

    public Vector3d toLocal(double x, double y, double z) {
        return rotation.transformInverse(new Vector3d(x, y, z).sub(position)).add(ref);
    }

    /**
     * The camera angles, in degrees as {yaw, pitch, roll}, of a viewer whose look (yaw, pitch) is
     * relative to the craft. The game builds the camera rotation as
     * {@code rotationYXZ(PI - yaw, -pitch, -roll)}; this composes that with the craft's rotation
     * and takes it apart again.
     *
     * <p>Looking straight up or down (the game clamps pitch to exactly 90) is a gimbal lock: yaw and
     * roll turn about the same line, only their difference or sum matters, and the library's
     * extraction returns each of them as the angle of a vanishing pair, so a tiny change of the look
     * jumps yaw by tens of degrees and the view shakes. There roll is set to 0 and yaw is read from
     * where the camera's x axis points.
     */
    public static float[] cameraAngles(Quaterniondc craft, float yaw, float pitch) {
        Quaterniond look = new Quaterniond().rotationYXZ(Math.PI - Math.toRadians(yaw), -Math.toRadians(pitch), 0);
        Quaterniond turned = new Quaterniond(craft).mul(look);
        Vector3d euler = turned.getEulerAnglesYXZ(new Vector3d());
        if (Math.abs(euler.x) > Math.PI / 2 - GIMBAL_RADIANS) {
            Vector3d side = turned.transform(new Vector3d(1, 0, 0));
            euler.set(Math.copySign(Math.PI / 2, euler.x), Math.atan2(-side.z, side.x), 0);
        }
        return new float[] {
            (float) (180 - Math.toDegrees(euler.y)),
            (float) -Math.toDegrees(euler.x),
            (float) -Math.toDegrees(euler.z)
        };
    }

    /** Within this angle of straight up or down, yaw and roll are not told apart. */
    private static final double GIMBAL_RADIANS = 1e-6;

    /**
     * Where the exterior camera sits so that the craft's centre is straight ahead of it: {@code distance}
     * behind the centre along the (unit) look direction.
     */
    public static Vector3d exteriorCamera(Vector3dc centre, double lookX, double lookY, double lookZ, double distance) {
        return new Vector3d(centre.x() - lookX * distance, centre.y() - lookY * distance, centre.z() - lookZ * distance);
    }

    /** A rotation from Minecraft-style angles in degrees: yaw, then pitch (nose down), then roll. */
    public static Quaterniond orientation(double yaw, double pitch, double roll) {
        return new Quaterniond().rotationYXZ(-Math.toRadians(yaw), Math.toRadians(pitch), Math.toRadians(roll));
    }
}
