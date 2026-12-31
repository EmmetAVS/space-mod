package session;

import net.minecraft.world.phys.Vec3;

/** Where a picture is taken from: a place, or null for the player's own eyes, and a direction in degrees. */
public record View(String name, Vec3 place, float yaw, float pitch) {}
