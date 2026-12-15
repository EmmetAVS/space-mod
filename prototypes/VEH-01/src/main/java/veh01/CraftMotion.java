package veh01;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import net.minecraft.nbt.CompoundTag;

/**
 * A craft's motion as a description evaluated at {@code n}, the ticks since it started. It is always
 * computed from {@code n}, never accumulated, so server and client agree for the same {@code n}.
 *
 * @param start position of the reference point at n = 0
 * @param rotation rotation at n = 0
 * @param velocity metres per second, world axes
 * @param axis unit spin axis, world axes
 * @param rate spin in radians per second
 * @param epoch changes whenever the description is replaced
 */
public record CraftMotion(Vector3d start, Quaterniond rotation, Vector3d velocity, Vector3d axis, double rate, int epoch) {
    public static final double TICKS_PER_SECOND = 20;

    public static CraftMotion still(Vector3d position, Quaterniond rotation) {
        return new CraftMotion(new Vector3d(position), new Quaterniond(rotation), new Vector3d(), new Vector3d(0, 1, 0), 0, 0);
    }

    public Vector3d positionAt(double n) {
        return new Vector3d(velocity).mul(n / TICKS_PER_SECOND).add(start);
    }

    public Quaterniond rotationAt(double n) {
        return new Quaterniond().fromAxisAngleRad(axis, rate * n / TICKS_PER_SECOND).mul(rotation);
    }

    /** A new description that starts at this one's pose at {@code n}, with the given movement. */
    public CraftMotion reanchor(double n, Vector3d newVelocity, Vector3d newAxis, double newRate) {
        Vector3d unit = newAxis.lengthSquared() > 0 ? new Vector3d(newAxis).normalize() : new Vector3d(0, 1, 0);
        return new CraftMotion(positionAt(n), rotationAt(n).normalize(), new Vector3d(newVelocity), unit, newRate, epoch + 1);
    }

    /** The same, but turned at once to {@code newRotation}. */
    public CraftMotion reoriented(double n, Quaterniond newRotation) {
        return new CraftMotion(positionAt(n), new Quaterniond(newRotation), new Vector3d(velocity), new Vector3d(axis), rate, epoch + 1);
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        put(tag, "start", start);
        tag.putDouble("qx", rotation.x);
        tag.putDouble("qy", rotation.y);
        tag.putDouble("qz", rotation.z);
        tag.putDouble("qw", rotation.w);
        put(tag, "velocity", velocity);
        put(tag, "axis", axis);
        tag.putDouble("rate", rate);
        tag.putInt("epoch", epoch);
        return tag;
    }

    public static CraftMotion fromTag(CompoundTag tag) {
        return new CraftMotion(
                get(tag, "start"),
                new Quaterniond(tag.getDouble("qx"), tag.getDouble("qy"), tag.getDouble("qz"), tag.getDouble("qw")),
                get(tag, "velocity"),
                get(tag, "axis"),
                tag.getDouble("rate"),
                tag.getInt("epoch"));
    }

    private static void put(CompoundTag tag, String key, Vector3d v) {
        tag.putDouble(key + "X", v.x);
        tag.putDouble(key + "Y", v.y);
        tag.putDouble(key + "Z", v.z);
    }

    private static Vector3d get(CompoundTag tag, String key) {
        return new Vector3d(tag.getDouble(key + "X"), tag.getDouble(key + "Y"), tag.getDouble(key + "Z"));
    }
}
