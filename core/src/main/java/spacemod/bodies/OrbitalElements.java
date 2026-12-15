package spacemod.bodies;

import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Keplerian elements of an elliptic orbit about a parent body, at the element epoch.
 *
 * @param semiMajorAxis a, in m
 * @param eccentricity e, in [0, 1)
 * @param inclination i, in radians
 * @param ascendingNode Ω, longitude of the ascending node, in radians
 * @param argumentOfPeriapsis ω, in radians
 * @param meanAnomaly M₀, mean anomaly at the element epoch, in radians
 * @param provenance where the values come from, and how far that has been confirmed
 */
public record OrbitalElements(double semiMajorAxis, double eccentricity, double inclination,
        double ascendingNode, double argumentOfPeriapsis, double meanAnomaly, String provenance) {

    /** The state these elements describe, about a parent with gravitational parameter {@code mu}. */
    StateVector toState(double mu) {
        double e = eccentricity;
        double ea = eccentricAnomaly();
        double cos = StrictMath.cos(ea);
        double sin = StrictMath.sin(ea);
        double b = Math.sqrt(1.0 - e * e);
        double speed = Math.sqrt(mu / semiMajorAxis) / (1.0 - e * cos);
        return new StateVector(
                fromPerifocal(semiMajorAxis * (cos - e), semiMajorAxis * b * sin),
                fromPerifocal(-speed * sin, speed * b * cos));
    }

    /** Solves Kepler's equation E − e·sin E = M₀ by Newton's method. */
    double eccentricAnomaly() {
        double m = Math.IEEEremainder(meanAnomaly, 2.0 * Math.PI);
        double ea = m;
        for (int k = 0; k < 50; k++) {
            double delta = (ea - eccentricity * StrictMath.sin(ea) - m)
                    / (1.0 - eccentricity * StrictMath.cos(ea));
            ea -= delta;
            if (Math.abs(delta) <= 1e-15) {
                return ea;
            }
        }
        throw new IllegalStateException("Kepler's equation did not converge for " + this);
    }

    /** Rotates an in-plane vector (x towards periapsis) by Rz(Ω)·Rx(i)·Rz(ω). */
    private Vector3 fromPerifocal(double x, double y) {
        double cw = StrictMath.cos(argumentOfPeriapsis);
        double sw = StrictMath.sin(argumentOfPeriapsis);
        double x1 = cw * x - sw * y;
        double y1 = sw * x + cw * y;
        double y2 = StrictMath.cos(inclination) * y1;
        double z2 = StrictMath.sin(inclination) * y1;
        double cn = StrictMath.cos(ascendingNode);
        double sn = StrictMath.sin(ascendingNode);
        return new Vector3(cn * x1 - sn * y2, sn * x1 + cn * y2, z2);
    }
}
