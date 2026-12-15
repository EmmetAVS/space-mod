package spacemod.craft.math;

import java.util.Optional;
import java.util.function.IntPredicate;
import spacemod.craft.CraftDesign;

/** Which seat of a craft a ray selects. */
public final class SeatRay {
    /** A seat and the distance along the ray, in blocks, at which the ray enters its box. */
    public record Hit(int seat, double distance) {}

    /**
     * The nearest seat, among those {@code considered}, whose box the ray enters within
     * {@code maxDistance}. Origin and direction are in world coordinates.
     */
    public static Optional<Hit> nearest(
            Vec origin, Vec direction, double maxDistance, CraftPose pose, IntPredicate considered) {
        Vec from = pose.toLocal(origin);
        Vec along = pose.rotation().conjugate().apply(direction.scale(1 / direction.length()));
        Hit best = null;
        for (int seat = 0; seat < CraftDesign.SEATS.size(); seat++) {
            if (!considered.test(seat)) {
                continue;
            }
            double distance = entry(from, along, CraftDesign.SEATS.get(seat));
            if (distance <= maxDistance && (best == null || distance < best.distance())) {
                best = new Hit(seat, distance);
            }
        }
        return Optional.ofNullable(best);
    }

    /** Distance at which the ray enters the unit box at {@code low}, or infinity if it never does. */
    private static double entry(Vec from, Vec along, Vec low) {
        double[] o = {from.x() - low.x(), from.y() - low.y(), from.z() - low.z()};
        double[] d = {along.x(), along.y(), along.z()};
        double enter = 0;
        double leave = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            if (d[axis] == 0) {
                if (o[axis] < 0 || o[axis] > 1) {
                    return Double.POSITIVE_INFINITY;
                }
                continue;
            }
            double a = -o[axis] / d[axis];
            double b = (1 - o[axis]) / d[axis];
            enter = Math.max(enter, Math.min(a, b));
            leave = Math.min(leave, Math.max(a, b));
        }
        return enter <= leave ? enter : Double.POSITIVE_INFINITY;
    }

    private SeatRay() {}
}
