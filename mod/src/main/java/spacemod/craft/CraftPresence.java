package spacemod.craft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import spacemod.SpaceMod;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/**
 * Keeps the world in step with the craft records: which entity stands for each, and that the
 * connected players aboard are in their seats.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class CraftPresence {
    /** Loads the chunk of a craft a returning player is being brought to. */
    private static final TicketType<ChunkPos> RETURNING =
            TicketType.create("spacemod_returning", Comparator.comparingLong(ChunkPos::toLong), 40);

    /**
     * The only way a craft entity becomes the representation of a record. Lowest priority, so that
     * nothing has been registered for an entity that another listener refuses.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof CraftEntity craft)) {
            return;
        }
        Universe universe = Universe.of(level.getServer());
        CraftRecord known = universe.craft(craft.craftId()).orElse(null);
        if (known != null && known.entity() == craft) {
            return; // Created for its record by tick().
        }
        if (known != null || universe.retired(craft.craftId())) {
            event.setCanceled(true);
            return;
        }
        if (level.dimension() != SpaceDimension.KEY) {
            // A craft an earlier build let out of space is left alone, and kept in its chunk.
            if (!event.loadedFromDisk()) {
                event.setCanceled(true);
            }
            return;
        }
        universe.register(craft.adopt(event.loadedFromDisk()));
    }

    /** The record's entity, if it is in the world. */
    public static CraftEntity loaded(CraftRecord record) {
        return record.entity() instanceof CraftEntity craft && !craft.isRemoved()
                && craft.level() instanceof ServerLevel level && level.getEntity(craft.getId()) == craft
                ? craft : null;
    }

    /** Called once a server tick, after the clock. */
    public static void tick(MinecraftServer server) {
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        if (space == null) {
            return;
        }
        Universe universe = Universe.of(server);
        List<CraftEntity> unsaved = new ArrayList<>();
        for (CraftRecord record : List.copyOf(universe.crafts())) {
            Entity entity = record.entity();
            boolean ready = ready(space, record.position());
            // One that has moved into a chunk that is not loaded stays in memory, hidden.
            if (entity != null && !entity.isRemoved() && loaded(record) == null && !ready) {
                entity.discard();
            }
            if (ready && (record.entity() == null || record.entity().isRemoved())) {
                space.addFreshEntity(CraftEntity.of(space, record));
            }
            CraftEntity craft = loaded(record);
            if (craft != null && craft.needsDiskCopy()) {
                unsaved.add(craft);
            }
            for (Map.Entry<UUID, Integer> entry : List.copyOf(record.aboard().entrySet())) {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null && !CraftEvents.isLeaving(player)) {
                    bring(space, record, player, entry.getValue());
                }
            }
        }
        // A craft from an earlier build stays in its chunk until the universe file holds it.
        if (!unsaved.isEmpty() && universe.flush(server)) {
            unsaved.forEach(CraftEntity::savedInUniverse);
        }
    }

    private static boolean ready(ServerLevel space, Vec position) {
        BlockPos block = BlockPos.containing(position.x(), position.y(), position.z());
        return space.areEntitiesLoaded(ChunkPos.asLong(block)) && space.isPositionEntityTicking(block);
    }

    /** Moves a connected player aboard towards their craft and, once it is there, seats them. */
    static void bring(ServerLevel space, CraftRecord record, ServerPlayer player, int seat) {
        if (!player.isAlive() || player.isRemoved()
                || player.getVehicle() instanceof CraftEntity ridden && ridden.craftId().equals(record.id())) {
            return;
        }
        Vec eye = new CraftPose(record.position(), record.rotation()).toWorld(CraftDesign.eye(seat));
        Vec3 feet = new Vec3(eye.x(), eye.y() - player.getEyeHeight(), eye.z());
        ChunkPos chunk = new ChunkPos(BlockPos.containing(feet));
        if (!ready(space, record.position())) {
            ChunkPos centre = new ChunkPos(BlockPos.containing(
                    record.position().x(), record.position().y(), record.position().z()));
            space.getChunkSource().addRegionTicket(RETURNING, centre, 2, centre);
        }
        if (player.level() != space || player.position().distanceToSqr(feet) > 64
                || !space.hasChunk(chunk.x, chunk.z) && player.position().distanceToSqr(feet) > 1) {
            move(space, player, feet);
        }
        CraftEntity craft = loaded(record);
        if (craft == null || player.level() != space) {
            return;
        }
        int free = craft.occupant(seat) == null ? seat : -1;
        for (int other = 0; free < 0 && other < CraftRecord.SEATS; other++) {
            free = craft.occupant(other) == null ? other : -1;
        }
        if (free >= 0) {
            craft.board(player, free);
        } else {
            // Every seat was taken while they were away.
            Vec body = craft.pose().toWorld(CraftDesign.standing(seat));
            record.aboard().remove(player.getUUID());
            move(space, player, new Vec3(body.x(), body.y() - 0.9, body.z()));
        }
    }

    private static void move(ServerLevel space, ServerPlayer player, Vec3 to) {
        CraftEvents.moving(player, () -> {
            player.stopRiding();
            if (player.level() == space) {
                player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot());
            } else {
                player.teleportTo(space, to.x, to.y, to.z, player.getYRot(), player.getXRot());
            }
        });
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        // Or the chunks follow only once the client moves, which it cannot without them.
        player.serverLevel().getChunkSource().move(player);
    }

    private CraftPresence() {}
}
