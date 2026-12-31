package spacemod.plan;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import spacemod.orbit.Vector3;

public final class Lambert {
    public record Arc(Vector3 departureVelocity, Vector3 arrivalVelocity) {
        public Arc {
            Objects.requireNonNull(departureVelocity, "departureVelocity");
            Objects.requireNonNull(arrivalVelocity, "arrivalVelocity");
        }
    }

    private Lambert() {}

    private static boolean zero(Vector3 a) {
        return a.x() == 0 && a.y() == 0 && a.z() == 0;
    }

    public static List<Arc> solve(double mu, Vector3 from, Vector3 to, long micros, Vector3 normal, int revolutions) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(normal, "normal");
        if (!(mu > 0 && mu < Double.POSITIVE_INFINITY) || micros <= 0 || revolutions < 0 || !from.isFinite()
            || !to.isFinite() || !normal.isFinite() || zero(from) || zero(to) || zero(normal)) {
            throw new IllegalArgumentException("Lambert");
        }
        List<Arc> arcs = new ArrayList<>();
        for (double[] v : core08.StandIn.lambert(mu, from, to, micros, normal, revolutions)) {
            Arc arc = new Arc(new Vector3(v[0], v[1], v[2]), new Vector3(v[3], v[4], v[5]));
            if (arc.departureVelocity.isFinite() && arc.arrivalVelocity.isFinite()) {
                arcs.add(arc);
            }
        }
        return List.copyOf(arcs);
    }
}
