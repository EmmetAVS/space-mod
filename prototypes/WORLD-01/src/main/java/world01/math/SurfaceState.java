package world01.math;

import spacemod.craft.math.Quat;
import spacemod.orbit.Vector3;

/** One craft in a surface dimension: metres and metres per second relative to the ground, Minecraft's axes. */
public record SurfaceState(Vector3 position, Vector3 velocity, Quat rotation) {}
