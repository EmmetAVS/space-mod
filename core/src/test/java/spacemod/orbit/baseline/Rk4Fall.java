package spacemod.orbit.baseline;

import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Direct numerical integration of a short span, as an independent check. Test use only. */
public final class Rk4Fall {

    private Rk4Fall() {
    }

    public static StateVector integrate(StateVector s, double mu, double duration, long steps) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        double[] y = {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()};
        new Rk4Propagator().propagate(y, mu, duration / steps, steps);
        return new StateVector(new Vector3(y[0], y[1], y[2]), new Vector3(y[3], y[4], y[5]));
    }
}
