package spacemod.orbit;

/**
 * The type of conic, from the sign of α = 2/|r₀| − |v₀|²/μ. Informational only: the propagator
 * uses one formulation for all three.
 */
public enum Conic {
    ELLIPTIC, PARABOLIC, HYPERBOLIC;

    static Conic ofAlpha(double alpha) {
        return alpha > 0.0 ? ELLIPTIC : alpha < 0.0 ? HYPERBOLIC : PARABOLIC;
    }
}
