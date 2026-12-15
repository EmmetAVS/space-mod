package spacemod.craft.math;

/**
 * Minecraft camera angles in degrees. The game builds the camera rotation as
 * {@code rotationYXZ(PI - yaw, -pitch, -roll)}.
 */
public record CameraAngles(float yaw, float pitch, float roll) {
    private static final Vec X = new Vec(1, 0, 0);
    private static final Vec Y = new Vec(0, 1, 0);
    private static final Vec Z = new Vec(0, 0, 1);
    /** Below this horizontal length of the look direction, it says nothing about yaw. */
    private static final double VERTICAL = 1e-9;

    public Quat rotation() {
        return yawPitch(yaw, pitch).mul(Quat.about(Z, -Math.toRadians(roll)));
    }

    private static Quat yawPitch(double yaw, double pitch) {
        return Quat.about(Y, Math.PI - Math.toRadians(yaw)).mul(Quat.about(X, -Math.toRadians(pitch)));
    }

    /**
     * The world camera angles of a viewer whose look (yaw, pitch) is relative to a craft.
     *
     * <p>Near straight up or down, yaw and roll turn about almost the same line, so extracting each
     * independently gives a pair that does not add up and the view shakes. Roll is therefore
     * whatever remains after the yaw and pitch actually chosen, so that the three together are the
     * intended rotation however ill-defined yaw was.
     */
    public static CameraAngles of(Quat craft, float relativeYaw, float relativePitch) {
        Quat camera = craft.mul(yawPitch(relativeYaw, relativePitch));
        Vec forward = camera.apply(new Vec(0, 0, -1));
        double horizontal = Math.hypot(forward.x(), forward.z());
        double pitch = Math.toDegrees(Math.atan2(-forward.y(), horizontal));
        double yaw;
        if (horizontal > VERTICAL) {
            yaw = Math.toDegrees(Math.atan2(-forward.x(), forward.z()));
        } else {
            Vec side = camera.apply(X);
            yaw = Math.toDegrees(Math.atan2(-side.z(), -side.x()));
        }
        Quat rest = yawPitch(yaw, pitch).conjugate().mul(camera);
        double roll = -Math.toDegrees(2 * Math.atan2(rest.z(), rest.w()));
        return new CameraAngles((float) yaw, (float) pitch, (float) Math.IEEEremainder(roll, 360));
    }
}
