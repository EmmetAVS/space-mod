package spacemod.space;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import spacemod.SpaceMod;

/** The shared space dimension, defined by {@code data/spacemod/dimension*}, and travel to it. */
public final class SpaceDimension {
    public static final ResourceKey<Level> KEY = ResourceKey.create(
            Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "space"));
    public static final Vec3 ENTRY = new Vec3(0.5, 64.0, 0.5);

    /** Moves the player to the entry point; false if the player did not arrive. */
    public static boolean enter(ServerPlayer player) {
        return move(player, player.server.getLevel(KEY), ENTRY);
    }

    /** Returns a player in space to the overworld spawn; false for anyone not moved. */
    public static boolean leave(ServerPlayer player) {
        if (player.level().dimension() != KEY) {
            return false;
        }
        ServerLevel overworld = player.server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        return move(player, overworld, Vec3.atBottomCenterOf(spawn));
    }

    private static boolean move(ServerPlayer player, ServerLevel level, Vec3 to) {
        player.teleportTo(level, to.x, to.y, to.z, player.getYRot(), player.getXRot());
        // Another mod may cancel the dimension change.
        if (player.level() != level) {
            return false;
        }
        player.resetFallDistance();
        return true;
    }

    private SpaceDimension() {}
}
