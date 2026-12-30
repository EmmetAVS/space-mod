package spacemod.craft;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import spacemod.universe.CraftRecord;

/** WORLD-01: what a crossing needs of this package's non-public parts. */
public final class CrossingAccess {
    /** A new entity for {@code record}, where its place says, added to {@code level}. */
    public static CraftEntity represent(ServerLevel level, CraftRecord record) {
        CraftEntity craft = CraftEntity.of(level, record);
        level.addFreshEntity(craft);
        return craft;
    }

    public static void handOver(CraftEntity old) {
        old.handOver();
    }

    /** Runs {@code move} so that the player's changing dimension does not end their being aboard. */
    public static void moving(ServerPlayer player, Runnable move) {
        CraftEvents.moving(player, move);
    }

    /** @return null on success, otherwise why not */
    public static String seat(CraftEntity craft, ServerPlayer player, int seat) {
        return craft.board(player, seat, true);
    }

    public static boolean leaving(ServerPlayer player) {
        return CraftEvents.isLeaving(player);
    }

    private CrossingAccess() {}
}
