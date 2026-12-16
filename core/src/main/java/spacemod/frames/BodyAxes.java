package spacemod.frames;

import spacemod.orbit.Vector3;

/** A body's right-handed basis in astronomical axes: 0° longitude, 90° east, and north. */
public record BodyAxes(Vector3 primeMeridian, Vector3 east, Vector3 pole) {
    public BodyAxes {
        Checks.finite(primeMeridian, "primeMeridian");
        Checks.finite(east, "east");
        Checks.finite(pole, "pole");
    }
}
