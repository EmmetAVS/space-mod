package spacemod.sky;

/**
 * A celestial body of the scene, in the Earth-centred astronomical frame, in metres.
 *
 * @param spinAxis {@code k} of CORE-02 section 4, or null for a body with no surface map
 * @param primeMeridian {@code i0} of CORE-02 section 4, or null
 */
public record SkyBody(String id, SkyVector centre, double radius, SkyVector spinAxis,
        SkyVector primeMeridian) {
    public boolean hasMap() {
        return spinAxis != null;
    }
}
