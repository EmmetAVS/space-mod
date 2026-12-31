package spacemod.plan;

import java.util.Random;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Orbits and random cases shared by the tests of this package. */
final class Fixtures {
    static final BodyCatalog CATALOG = new BodyCatalog();
    static final double EARTH = CATALOG.body(BodyCatalog.EARTH).mu();
    static final double MOON = CATALOG.body(BodyCatalog.MOON).mu();
    static final double SUN = CATALOG.body(BodyCatalog.SUN).mu();
    static final String[] BODIES = {BodyCatalog.EARTH, BodyCatalog.MOON, BodyCatalog.SUN};

    /** The placeholder craft and a larger one (the spec's engines for flown cases). */
    static final Propulsion SMALL = new Propulsion(1000, 20000, 3000);
    static final Propulsion LARGE = new Propulsion(5000, 200000, 3400);

    private Fixtures() {}

    static double mu(String body) {
        return CATALOG.body(body).mu();
    }

    /** A state from orbital elements; angles in degrees, {@code anomaly} the true anomaly. */
    static StateVector orbit(double mu, double a, double e, double inclination, double node,
            double periapsis, double anomaly) {
        double p = a * (1 - e * e);
        double nu = Math.toRadians(anomaly);
        double r = p / (1 + e * Math.cos(nu));
        double k = Math.sqrt(mu / p);
        Vector3 position = turn(new Vector3(r * Math.cos(nu), r * Math.sin(nu), 0), inclination,
                node, periapsis);
        Vector3 velocity = turn(new Vector3(-k * Math.sin(nu), k * (e + Math.cos(nu)), 0),
                inclination, node, periapsis);
        return new StateVector(position, velocity);
    }

    private static Vector3 turn(Vector3 v, double inclination, double node, double periapsis) {
        return aboutZ(aboutX(aboutZ(v, periapsis), inclination), node);
    }

    private static Vector3 aboutZ(Vector3 v, double degrees) {
        double c = Math.cos(Math.toRadians(degrees));
        double s = Math.sin(Math.toRadians(degrees));
        return new Vector3(c * v.x() - s * v.y(), s * v.x() + c * v.y(), v.z());
    }

    private static Vector3 aboutX(Vector3 v, double degrees) {
        double c = Math.cos(Math.toRadians(degrees));
        double s = Math.sin(Math.toRadians(degrees));
        return new Vector3(v.x(), c * v.y() - s * v.z(), s * v.y() + c * v.z());
    }

    static Craft craft(String body, Propulsion engine, StateVector state, double propellant) {
        return new Craft(body, engine, new FlightState(0, state, propellant));
    }

    /** The state of the coast through {@code state} at {@code from}, at {@code t}. */
    static StateVector coast(String body, long from, StateVector state, long t) {
        if (!(Coast.of(new AstroState(body, from, state), mu(body)).at(t)
                instanceof CoastResult.Success s)) {
            throw new AssertionError("no coast");
        }
        return s.state().state();
    }

    static Vector3 direction(Random random) {
        while (true) {
            Vector3 v = new Vector3(2 * random.nextDouble() - 1, 2 * random.nextDouble() - 1,
                    2 * random.nextDouble() - 1);
            double n = v.norm();
            if (n > 0.1 && n <= 1) {
                return v.scale(1 / n);
            }
        }
    }

    static double logUniform(Random random, double low, double high) {
        return low * Math.exp(random.nextDouble() * Math.log(high / low));
    }
}
