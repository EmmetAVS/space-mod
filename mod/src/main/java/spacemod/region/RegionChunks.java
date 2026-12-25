package spacemod.region;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.EventHooks;
import spacemod.orbit.Vector3;
import spacemod.region.Halt.Kind;
import spacemod.region.Halt.Step;

/**
 * Loads the chunks a transfer arrives in, without the server thread waiting for them, and shows them
 * to the players it moves. The only user of the parts of Minecraft's chunk code that are not public.
 */
public final class RegionChunks {
    /**
     * Chunks around each arrival that are sent ahead of it, in each direction: all that a client sees
     * at view distance 2, and enough at any other for whatever is there to be drawn at once.
     */
    private static final int AROUND = 3;
    /** Far enough that the outermost of those can be sent. */
    private static final int TICKET_RADIUS = AROUND + 1;
    /** How long chunks are kept after they were last asked for, so that the players' own loading takes over. */
    private static final int KEEP_TICKS = 60;
    private static final int HOLD_TICKS = Integer.getInteger("spacemod.region.holdChunks", 0);
    // Without Minecraft's own timeout, which stands still while the game is frozen.
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("spacemod_region", Comparator.comparingLong(ChunkPos::toLong));

    private record Place(ServerLevel level, ChunkPos chunk) {}

    private static final class Held {
        int lapses;
        /** The tick in which the chunk was first found ready, or -1. */
        int readySince = -1;
    }

    private static final class Asked {
        final int since;
        int last;

        Asked(int since) {
            this.since = since;
        }
    }

    private final Map<Place, Held> held = new HashMap<>();
    private final Map<Object, Asked> asked = new HashMap<>();
    private int tick;

    /** Once a server tick, before anything is asked for. */
    void tick(int serverTick) {
        // Whoever still wants chunks asks for them every tick.
        asked.values().removeIf(request -> request.last < tick);
        tick = serverTick;
        held.entrySet().removeIf(entry -> {
            if (entry.getValue().lapses > tick) {
                return false;
            }
            Place place = entry.getKey();
            place.level.getChunkSource().removeRegionTicket(TICKET, place.chunk, TICKET_RADIUS, place.chunk);
            return true;
        });
    }

    /**
     * Asks for the chunks around some positions, and says whether entities run there and the chunks
     * can be sent. Until it does, ask again every tick.
     *
     * @param request names what is waiting, from tick to tick
     */
    boolean ready(ServerLevel level, Object request, Collection<Vector3> positions, Kind kind) {
        Asked since = asked.get(request);
        boolean first = since == null;
        if (first) {
            since = new Asked(tick);
            asked.put(request, since);
        }
        since.last = tick;
        boolean ready = true;
        for (ChunkPos chunk : chunks(positions)) {
            ready &= ready(level, chunk);
        }
        if (first) {
            Halt.at(kind, Step.ASKED);
        }
        return ready && tick - since.since >= HOLD_TICKS;
    }

    /** Whether something waited for chunks in the last tick. */
    boolean isAsked() {
        return !asked.isEmpty();
    }

    /** Loads the chunks around some positions that something will soon be at, and keeps them for a while. */
    void keep(ServerLevel level, Collection<Vector3> positions) {
        chunks(positions).forEach(chunk -> hold(level, chunk));
    }

    private Held hold(ServerLevel level, ChunkPos chunk) {
        Held state = held.computeIfAbsent(new Place(level, chunk), place -> {
            level.getChunkSource().addRegionTicket(TICKET, chunk, TICKET_RADIUS, chunk);
            return new Held();
        });
        state.lapses = tick + KEEP_TICKS;
        return state;
    }

    private boolean ready(ServerLevel level, ChunkPos chunk) {
        Held state = hold(level, chunk);
        if (!runsEntities(level, chunk.getMiddleBlockPosition(0)) || !canBeSent(level, chunk)) {
            state.readySince = -1;
            return false;
        }
        if (state.readySince < 0) {
            state.readySince = tick;
        }
        // Not in the tick it became so: Minecraft may still be about to mark it as due to be sent to
        // the players who see it, which would undo sending it ahead.
        return state.readySince < tick;
    }

    /** Whether an entity put there is ticked, and those saved there are in the world. */
    public static boolean runsEntities(ServerLevel level, BlockPos at) {
        return level.areEntitiesLoaded(ChunkPos.asLong(at)) && level.isPositionEntityTicking(at);
    }

    private static boolean canBeSent(ServerLevel level, ChunkPos centre) {
        ChunkMap map = level.getChunkSource().chunkMap;
        for (int dx = -AROUND; dx <= AROUND; dx++) {
            for (int dz = -AROUND; dz <= AROUND; dz++) {
                if (map.getChunkToSend(ChunkPos.asLong(centre.x + dx, centre.z + dz)) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Set<ChunkPos> chunks(Collection<Vector3> positions) {
        Set<ChunkPos> chunks = new HashSet<>();
        positions.forEach(position -> chunks.add(Coordinates.chunk(position)));
        return chunks;
    }

    /**
     * Shows players who have just been moved where they are: each gets the chunks around every
     * arrival, and only then does Minecraft look at what each of them sees. A client keeps an entity
     * only while the server holds the chunk under it to have been sent (REGION-02).
     */
    void show(ServerLevel level, Collection<ServerPlayer> players, Collection<Entity> moved) {
        ChunkMap map = level.getChunkSource().chunkMap;
        Set<ChunkPos> around = new LinkedHashSet<>();
        players.forEach(player -> addAround(around, player.chunkPosition(), AROUND));
        moved.forEach(entity -> addAround(around, entity.chunkPosition(), 1));
        // The same for everyone who gets it, and slow to make.
        Map<ChunkPos, Packet<?>> packets = new HashMap<>();
        for (ServerPlayer player : players) {
            PlayerChunkSender sender = player.connection.chunkSender;
            ChunkTrackingView before = player.getChunkTrackingView();
            Set<ChunkPos> has = new HashSet<>();
            for (ChunkPos chunk : around) {
                if (before.contains(chunk) && !sender.isPending(chunk.toLong())) {
                    has.add(chunk);
                }
            }
            map.updateChunkTracking(player);
            for (ChunkPos chunk : around) {
                LevelChunk full = map.getChunkToSend(chunk.toLong());
                if (full == null || has.contains(chunk) || !player.getChunkTrackingView().contains(chunk)) {
                    continue;
                }
                // Takes it off the queue. One that is not queued would be dropped by the client instead.
                if (sender.isPending(chunk.toLong())) {
                    sender.dropChunk(player, chunk);
                }
                player.connection.send(packets.computeIfAbsent(chunk, c -> full.getAuxLightManager(c)
                        .sendLightDataTo(new ClientboundLevelChunkWithLightPacket(
                                full, level.getLightEngine(), null, null))));
                EventHooks.fireChunkSent(player, full, level);
            }
        }
        // Those who saw an entity hear where it is now. One who starts to see it would otherwise be
        // told that it is where the others last heard of it.
        for (Entity root : moved) {
            root.getSelfAndPassengers().forEach(entity -> {
                ChunkMap.TrackedEntity tracked = map.entityMap.get(entity.getId());
                if (tracked != null) {
                    entity.hasImpulse = true;
                    tracked.serverEntity.sendChanges();
                }
            });
        }
        // Every view before any tracker: moving one player asks all the others whether they still see them.
        for (ServerPlayer player : players) {
            level.getChunkSource().move(player);
        }
    }

    private static void addAround(Set<ChunkPos> chunks, ChunkPos centre, int radius) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                chunks.add(new ChunkPos(centre.x + dx, centre.z + dz));
            }
        }
    }
}
