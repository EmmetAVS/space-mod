package spacemod.events;

import java.util.UUID;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;

/** Orbits used by the event tests, built the way the CORE-04 prototype built them. */
final class Orbits {
    static final BodyCatalog CATALOG = new BodyCatalog();
    static final double MU = CATALOG.body(BodyCatalog.EARTH).mu();
    static final double R_EARTH = CATALOG.body(BodyCatalog.EARTH).radius();
    static final long S = 1_000_000L;
    static final long DAY = 86_400 * S;
    private static final KeplerPropagator K = new KeplerPropagator();

    private Orbits() {}

    static UUID id(int n) {
        return new UUID(0L, n);
    }

    static StateVector circular(double altitude, double inclinationDegrees, double phase) {
        double r = R_EARTH + altitude;
        double v = Math.sqrt(MU / r);
        double i = Math.toRadians(inclinationDegrees);
        return new StateVector(
                new Vector3(r * Math.cos(phase), r * Math.sin(phase) * Math.cos(i),
                        r * Math.sin(phase) * Math.sin(i)),
                new Vector3(-v * Math.sin(phase), v * Math.cos(phase) * Math.cos(i),
                        v * Math.cos(phase) * Math.sin(i)));
    }

    static StateVector propagate(StateVector s, double mu, double seconds) {
        return ((PropagationResult.Success) K.propagate(s, mu, seconds)).state();
    }

    static KeplerCoast coast(StateVector s, long t) {
        return new KeplerCoast(CATALOG, new AstroState(BodyCatalog.EARTH, t, s), false);
    }

    /** 400 km equatorial and 400.3 km at 51.6 degrees, nearly meeting at t = 30,000 s. */
    static KeplerCoast s1First() {
        return coast(propagate(circular(400e3, 0, 0), MU, -30_000), 0);
    }

    static KeplerCoast s1Second() {
        return coast(propagate(circular(400.3e3, 51.6, 0), MU, -30_000), 0);
    }

    /** Periapsis 90 km and apoapsis 600 km, starting at periapsis. */
    static KeplerCoast s3() {
        double rp = R_EARTH + 90e3;
        double ra = R_EARTH + 600e3;
        double a = (rp + ra) / 2;
        return coast(new StateVector(new Vector3(rp, 0, 0),
                new Vector3(0, Math.sqrt(MU * (2 / rp - 1 / a)), 0)), 0);
    }
}
