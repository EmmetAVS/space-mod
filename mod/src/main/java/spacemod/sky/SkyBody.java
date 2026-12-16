package spacemod.sky;

import spacemod.frames.BodyAxes;

/**
 * A celestial body of the scene, in the scene's astronomical frame, in metres.
 *
 * @param orientation basis for the surface map, or null for a body with no map
 */
public record SkyBody(String id, SkyVector centre, double radius, BodyAxes orientation) {
    public boolean hasMap() {
        return orientation != null;
    }
}
