package assy01;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/**
 * The held crafts of the running server. The record is the truth; the entity is made from it whenever its
 * chunk is there, and is never saved in a chunk, as the product does it.
 */
public final class Crafts {
    public static final boolean BASELINE = Boolean.getBoolean("assy01.baseline");
    private static Crafts current;

    public final MinecraftServer server;
    public final CraftStore store;
    final Map<Integer, HeldCraft> held = new TreeMap<>();
    int next = 1;

    private Crafts(MinecraftServer server) {
        this.server = server;
        this.store = BASELINE ? new OrdinaryStore(server)
                : new CraftStore(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("assy01"));
    }

    public static Crafts of(MinecraftServer server) {
        if (current == null || current.server != server) {
            current = new Crafts(server);
        }
        return current;
    }

    static void forget() {
        current = null;
    }

    public Collection<HeldCraft> all() {
        return held.values();
    }

    public HeldCraft get(int id) {
        return held.get(id);
    }

    public void move(HeldCraft craft, double dx, double dy, double dz) {
        ServerLevel level = server.getLevel(craft.dimension);
        // Who is on it, asked before it leaves them.
        List<ServerPlayer> riders = level == null ? List.of() : Aboard.riders(level, craft);
        Vec3 before = craft.place();
        craft.center.add(dx, dy, dz);
        craft.moved = true;
        if (level != null && !riders.isEmpty()) {
            // Or the craft's entity would be gone for a while from under those it carries far.
            keepTicking(level, craft, riders.getFirst());
            ChunkPos to = new ChunkPos(BlockPos.containing(craft.place()));
            level.getChunk(to.x, to.z);
        }
        follow(craft);
        if (level != null) {
            Aboard.moved(level, craft, craft.place().subtract(before), riders);
        }
    }

    /** Has entities in the craft's chunk tick for the next few ticks, so that the craft's is there. */
    static void keepTicking(ServerLevel level, HeldCraft craft, ServerPlayer forWhom) {
        // 2 around the chunk is what entities need; 1 would have the chunk tick its blocks alone.
        level.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT,
                new ChunkPos(BlockPos.containing(craft.place())), 2, forWhom.getId());
    }

    /** Turns the held craft about its centre by {@code degrees} around the world axis. */
    public void tilt(HeldCraft craft, double degrees, double ax, double ay, double az) {
        craft.attitude.premul(new org.joml.Quaterniond().rotationAxis(Math.toRadians(degrees), ax, ay, az)).normalize();
        craft.moved = true;
        follow(craft);
        ServerLevel level = server.getLevel(craft.dimension);
        if (level != null) {
            Aboard.turned(level, craft);
        }
    }

    private void follow(HeldCraft craft) {
        if (craft.entity != null && !craft.entity.isRemoved()) {
            craft.entity.follow(craft);
        }
    }

    /** Gives every held craft whose chunk is there its entity. */
    void tick() {
        for (HeldCraft craft : held.values()) {
            if (craft.entity != null && !craft.entity.isRemoved()) {
                continue;
            }
            ServerLevel level = server.getLevel(craft.dimension);
            BlockPos at = BlockPos.containing(craft.center.x, craft.center.y, craft.center.z);
            if (level != null && level.areEntitiesLoaded(ChunkPos.asLong(at)) && level.isPositionEntityTicking(at)) {
                CraftEntity entity = new CraftEntity(level, craft);
                if (level.addFreshEntity(entity)) {
                    craft.entity = entity;
                }
            }
        }
    }

    void dropEntity(HeldCraft craft) {
        if (craft.entity != null) {
            craft.entity.discard();
            craft.entity = null;
        }
    }

    /** Throws a held craft away, contents and all. For the session, which starts each step afresh. */
    public void discard(HeldCraft craft) {
        dropEntity(craft);
        held.remove(craft.id);
        store.delete(HeldCraft.name(craft.id) + ".state");
        store.delete(HeldCraft.name(craft.id) + ".contents");
    }

    /** Writes where the crafts are now, with the world. */
    public void savePoses() {
        for (HeldCraft craft : held.values()) {
            if (!craft.moved || craft.open) {
                continue;
            }
            String name = HeldCraft.name(craft.id) + ".state";
            try {
                CompoundTag state = store.read(name);
                if (state != null) {
                    store.write(name, craft.pose(state));
                    craft.moved = false;
                }
            } catch (IOException e) {
                Operation.LOG.error("cannot write where craft {} is; the old record stays", craft.id, e);
            }
        }
    }
}
