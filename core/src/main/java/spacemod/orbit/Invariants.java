package spacemod.orbit;

/**
 * Quantities that are constant in exact two-body motion.
 *
 * @param specificEnergy specific orbital energy |v|²/2 − μ/|r| (J/kg = m²/s²)
 * @param angularMomentum specific angular momentum r × v (m²/s)
 */
public record Invariants(double specificEnergy, Vector3 angularMomentum) {

    public static Invariants of(StateVector s, double mu) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        double energy = 0.5 * v.dot(v) - mu / r.norm();
        return new Invariants(energy, r.cross(v));
    }
}
