package spacemod.instruments;

import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.orbit.Vector3;

/**
 * Where a contact is as seen from the craft (UI-06 R4). Angles are in degrees.
 *
 * @param right with {@code up} and {@code ahead}, the unit vector to the contact in the craft's own
 *        frame; all 0 at no distance
 * @param bearing from the nose in the nose-right plane, 0 to 180
 * @param elevation above that plane, negative below it
 * @param offNose between the nose and the contact
 * @param relativeSpeed the size of the relative velocity (m/s)
 */
public record RelativeDirection(double distance, double right, double up, double ahead, double bearing,
        double elevation, double offNose, double relativeSpeed) {
    /** Above this elevation the bearing says nothing. */
    private static final double BEARING_LIMIT = 85;

    /**
     * @param separation the contact's position minus the craft's (m), in Minecraft's axes
     * @param relativeVelocity likewise (m/s)
     * @param attitude the rotation from craft-local directions (+z nose, +y up, +x left) to those axes
     */
    public static RelativeDirection of(Vector3 separation, Vector3 relativeVelocity, Quat attitude) {
        Vec local = attitude.conjugate().apply(new Vec(separation.x(), separation.y(), separation.z()));
        double distance = separation.norm();
        double right = distance == 0 ? 0 : -local.x() / distance;
        double up = distance == 0 ? 0 : local.y() / distance;
        double ahead = distance == 0 ? 0 : local.z() / distance;
        return new RelativeDirection(distance, right, up, ahead,
                Math.toDegrees(Math.atan2(Math.abs(right), ahead)),
                Math.toDegrees(Math.atan2(up, Math.hypot(right, ahead))),
                distance == 0 ? 0 : Math.toDegrees(Math.atan2(Math.hypot(right, up), ahead)),
                relativeVelocity.norm());
    }

    public String bearingText() {
        if (Math.abs(elevation) > BEARING_LIMIT) {
            return "--";
        }
        long degrees = Math.round(bearing);
        return degrees + "°" + (degrees == 0 || degrees == 180 ? "" : right < 0 ? " L" : " R");
    }

    public String elevationText() {
        long degrees = Math.round(Math.abs(elevation));
        return degrees + "°" + (degrees == 0 ? "" : elevation < 0 ? " DOWN" : " UP");
    }

    /** As the radar writes it beside the primary. */
    public String signedElevation() {
        long degrees = Math.round(elevation);
        return (degrees > 0 ? "+" : "") + degrees + "°";
    }

    public String offNoseText() {
        return Math.round(offNose) + "°";
    }
}
