package spacemod.orbit;

/**
 * Everything needed to check a propagation without reading the engine.
 *
 * @param algorithm always {@value KeplerPropagator#ALGORITHM}
 * @param settings the solver settings used
 * @param iterations solver steps taken, bisections included; 0 for a zero duration or a failure
 *     before solving
 * @param bisections how many of those steps were bisections of the bracket
 * @param revolutionsSkipped for ellipses, the whole number of periods removed from the duration
 *     before solving (signed); otherwise 0
 * @param conic the conic type, or {@code null} if the input was invalid
 * @param keplerResidualSeconds the universal Kepler equation's residual at the solution, divided
 *     by √μ (s); NaN if not solved
 * @param lagrangeIdentityResidual |f·ġ − ḟ·g − 1|, which is 0 in exact arithmetic; NaN if not
 *     solved
 * @param initial invariants of the initial state, or {@code null} if the input was invalid
 * @param finalInvariants invariants of the final state, or {@code null} on failure
 * @param energyDrift |E_f − E₀| / (μ / min(|r₀|, |r_f|)); NaN on failure
 * @param angularMomentumDrift |h_f − h₀| / |h₀|; NaN on failure
 * @param minimumDistanceInSpan the smallest distance from the centre over the closed span: the
 *     smaller endpoint distance, or the periapsis distance if a periapsis passage falls inside
 *     the span (m); never below {@code minimumDistanceFraction × |r₀|} on success; NaN on failure
 * @param accuracyGuaranteed true if and only if the inputs lie inside the supported operating
 *     range and the settings carry full guarantees ({@link SolverSettings#fullGuarantees()}), so
 *     the documented accuracy targets apply. Decided conservatively near the edges of the range.
 *     Always false on failure.
 */
public record Diagnostics(String algorithm, SolverSettings settings, int iterations,
        int bisections, long revolutionsSkipped, Conic conic, double keplerResidualSeconds,
        double lagrangeIdentityResidual, Invariants initial, Invariants finalInvariants,
        double energyDrift, double angularMomentumDrift, double minimumDistanceInSpan,
        boolean accuracyGuaranteed) {
}
