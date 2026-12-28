package spacemod.craft.math;

/**
 * Debug movement: a constant world velocity and a constant spin about one craft axis, from a
 * starting pose. The pose after n ticks is computed from n, never accumulated. A change of velocity
 * or spin re-anchors at the pose of that moment, which is what makes it continuous.
 *
 * @param velocity blocks per second along the dimension's axes
 * @param degreesPerSecond spin rate about {@code axis}, signed as {@link Axis} describes
 */
public record CraftMotion(CraftPose start, Vec velocity, Axis axis, double degreesPerSecond) {
    public static final double TICKS_PER_SECOND = 20;

    /**
     * A craft axis to spin about. Craft-local +z is the nose, +y the roof and +x the left side.
     * A positive rate is nose right for yaw, nose down for pitch and right side down for roll.
     */
    public enum Axis {
        YAW(new Vec(0, -1, 0)),
        PITCH(new Vec(1, 0, 0)),
        ROLL(new Vec(0, 0, 1));

        private final Vec vector;

        Axis(Vec vector) {
            this.vector = vector;
        }
    }

    public static CraftMotion still(CraftPose pose) {
        return new CraftMotion(pose, Vec.ZERO, Axis.YAW, 0);
    }

    /** The spin in craft-local axes, in radians per second. */
    public Vec localAngularVelocity() {
        return axis.vector.scale(Math.toRadians(degreesPerSecond));
    }

    public CraftPose poseAt(long ticks) {
        double seconds = ticks / TICKS_PER_SECOND;
        Quat spin = Quat.about(axis.vector, Math.toRadians(degreesPerSecond) * seconds);
        return new CraftPose(
                start.position().add(velocity.scale(seconds)),
                // On the right: the axis is fixed to the craft.
                start.rotation().mul(spin).normalized());
    }

    /** The same motion from {@code ticks} onwards with another velocity; the new motion counts from 0. */
    public CraftMotion withVelocity(long ticks, Vec newVelocity) {
        return new CraftMotion(poseAt(ticks), newVelocity, axis, degreesPerSecond);
    }

    /** The same motion from {@code ticks} onwards from another place; the new motion counts from 0. */
    public CraftMotion from(long ticks, Vec position) {
        return new CraftMotion(new CraftPose(position, poseAt(ticks).rotation()), velocity, axis, degreesPerSecond);
    }

    public CraftMotion withSpin(long ticks, Axis newAxis, double newDegreesPerSecond) {
        return new CraftMotion(poseAt(ticks), velocity, newAxis, newDegreesPerSecond);
    }

    public CraftMotion stopped(long ticks) {
        return still(poseAt(ticks));
    }
}
