package spacemod.coast;

import spacemod.bodies.Body;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The orbits FLY-01's debug commands make and accept (spec R1), and the quantities {@code info}
 * reports. The limits are rules of those commands only: nothing that holds or evaluates an orbit
 * applies them.
 */
public final class Placement {
    /** How far the lowest allowed periapsis is above the atmosphere boundary, m. */
    public static final double CLEARANCE = 1_000.0;
    public static final double MAX_APOAPSIS = 1e12;
    /** Lets an orbit placed exactly on a limit survive rounding, m. */
    private static final double TOLERANCE = 1e-3;

    /**
     * The shape of the orbit through a state. Distances are from the body's centre, m. An orbit
     * that is not closed has an infinite apoapsis and period.
     */
    public record Shape(boolean closed, double periapsis, double apoapsis, double periodSeconds) {}

    /** The state of R1's {@code circular}. The radius {@code R + h} must be positive. */
    public static StateVector circular(Body body, double altitude, double inclinationDegrees) {
        double r = body.radius() + altitude;
        double speed = Math.sqrt(body.mu() / r);
        double i = Math.toRadians(inclinationDegrees);
        return new StateVector(new Vector3(r, 0, 0),
                new Vector3(0, speed * Math.cos(i), speed * Math.sin(i)));
    }

    public static Shape shape(double mu, StateVector state) {
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        double distance = r.norm();
        double energy = v.dot(v) / 2 - mu / distance;
        Vector3 h = r.cross(v);
        // From the eccentricity vector: sqrt(1 - h^2/(mu a)) loses half the digits near a circle.
        double eccentricity = v.cross(h).scale(1 / mu).minus(r.scale(1 / distance)).norm();
        double periapsis = h.dot(h) / mu / (1 + eccentricity);
        if (!(energy < 0)) {
            return new Shape(false, periapsis, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
        }
        double a = -mu / (2 * energy);
        return new Shape(true, periapsis, a * (1 + eccentricity), 2 * Math.PI * Math.sqrt(a * a * a / mu));
    }

    /** Null if a craft may be placed in {@code state} about {@code body}, else why not. */
    public static String refusal(Body body, StateVector state) {
        Vector3 r = state.position();
        Vector3 v = state.velocity();
        if (!r.isFinite() || !v.isFinite()) {
            return "every number must be finite";
        }
        if (!(r.norm() > 0)) {
            return tooLow(body);
        }
        Shape shape = shape(body.mu(), state);
        if (!shape.closed()) {
            return "the orbit is not closed (it is not an ellipse or a circle)";
        }
        if (!(shape.periapsis() >= lowestPeriapsis(body) - TOLERANCE)) {
            return tooLow(body);
        }
        if (!(shape.apoapsis() <= MAX_APOAPSIS + TOLERANCE) || !Double.isFinite(shape.periodSeconds())) {
            return "the apoapsis would be more than 10^12 m from the body's centre";
        }
        return null;
    }

    private static double lowestPeriapsis(Body body) {
        Double atmosphere = body.atmosphereLimit();
        return body.radius() + (atmosphere == null ? 0 : atmosphere) + CLEARANCE;
    }

    private static String tooLow(Body body) {
        double altitude = (lowestPeriapsis(body) - body.radius()) / 1000;
        return "the periapsis must be at least " + Math.round(altitude) + " km up, 1 km above "
                + (body.atmosphereLimit() == null ? "the surface" : "the atmosphere");
    }

    private Placement() {}
}
