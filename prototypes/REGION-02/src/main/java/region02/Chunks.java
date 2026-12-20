package region02;

import java.util.List;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * Making a place ready to receive an entity. A chunk fetched within a tick cannot hold a visible
 * entity until the game has finished promoting it: an entity moved there before then drops out of
 * tracking, each client removes it and adds it again, and it can be unloaded with the chunk. The same
 * happens to a player sent the chunk ahead of time if the game only then marks it as due to be sent,
 * which it does once its light is done, on another thread.
 */
public final class Chunks {
    private static final TicketType<ChunkPos> ARRIVAL =
            TicketType.create("region02_arrival", java.util.Comparator.comparingLong(ChunkPos::toLong), 200);
    private static final long LIMIT_NANOS = 2_000_000_000L;

    /**
     * Holds the chunks at each place for a while and runs the chunk source's work until the game would
     * tick entities there
     * and could send the chunks.
     *
     * @return false if that took longer than two seconds
     */
    public static boolean ready(ServerLevel space, List<Vec3> places) {
        for (Vec3 at : places) {
            ChunkPos chunk = new ChunkPos(BlockPos.containing(at));
            space.getChunkSource().addRegionTicket(ARRIVAL, chunk, 3, chunk);
            space.getChunk(chunk.x, chunk.z);
        }
        long deadline = System.nanoTime() + LIMIT_NANOS;
        while (!places.stream().allMatch(at -> space.isPositionEntityTicking(BlockPos.containing(at))
                && space.getChunkSource().chunkMap.getChunkToSend(
                        new ChunkPos(BlockPos.containing(at)).toLong()) != null)) {
            if (System.nanoTime() > deadline) {
                return false;
            }
            if (!space.getChunkSource().pollTask()) {
                LockSupport.parkNanos(100_000);
            }
        }
        // What is still queued includes marking a newly prepared chunk as due to be sent to the players
        // who see it. Left until later, that would undo a chunk sent ahead.
        while (System.nanoTime() < deadline && space.getChunkSource().pollTask()) {
            // Each call runs one task.
        }
        return true;
    }

    /** Sends a player a chunk now, ahead of the game's own queue, and takes it off that queue. */
    static void send(ServerLevel space, ServerPlayer player, ChunkPos chunk) {
        var full = space.getChunk(chunk.x, chunk.z);
        // Forgetting a chunk that was not queued would make the client drop it, so only a queued one is.
        if (player.connection.chunkSender.isPending(chunk.toLong())) {
            player.connection.chunkSender.dropChunk(player, chunk);
        }
        player.connection.send(new ClientboundLevelChunkWithLightPacket(full, space.getLightEngine(), null, null));
    }

    private Chunks() {}
}
