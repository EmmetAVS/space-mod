package world01.math;

import spacemod.orbit.Vector3;

/**
 * Where on the surface dimension craft come down: the place on the globe the first of them came from, and the
 * block it was put over. Later craft with the same target arrive as far from there as they really are.
 */
public record Landing(double belowX, double belowZ, double blockX, double blockZ) {
    /** The block for a craft that is really over {@code below}. */
    public Vector3 block(Vector3 below) {
        return new Vector3(blockX + below.x() - belowX, below.y(), blockZ + below.z() - belowZ);
    }
}
