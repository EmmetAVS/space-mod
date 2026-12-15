package spacemod.bodies;

/**
 * One catalog entry. All quantities are SI. Fields that do not apply are null: the root has no
 * parent and no orbit, and a body without an atmosphere has no atmosphere limit.
 *
 * @param id namespaced name (CORE-02 §8)
 * @param parentId the body this one orbits, or null for the root
 * @param mu gravitational parameter, m³/s²
 * @param muProvenance source of {@code mu}
 * @param radius mean radius, m
 * @param radiusProvenance source of {@code radius}
 * @param atmosphereLimit top of the atmosphere in m above {@code radius}, or null if none
 * @param atmosphereProvenance source of {@code atmosphereLimit}, or null if none
 * @param orbit elements of the orbit about the parent at the element epoch, or null for the root
 */
public record Body(String id, String parentId, double mu, String muProvenance, double radius,
        String radiusProvenance, Double atmosphereLimit, String atmosphereProvenance,
        OrbitalElements orbit) {
}
