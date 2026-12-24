package region04;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.ChunkEntities;

/** Things of a region that are saved with the records instead of in chunks. */
public final class Held {
    private static final class Thing {
        Entity entity;
        CompoundTag last;
    }

    private static final Map<UUID, Thing> THINGS = new LinkedHashMap<>();

    /** Things a chunk file may still hold a copy of. */
    private static final Set<UUID> TAKEN = new HashSet<>();
    /** Writes our file; run before any chunk is written without something the file does not have yet. */
    static Runnable fileFirst;
    private static boolean unwritten;

    /** Takes over a thing, with its riders, that Minecraft has saved in a chunk. */
    static void adopt(Entity entity) {
        entity.getSelfAndPassengers().forEach(e -> TAKEN.add(e.getUUID()));
        hold(entity);
        unwritten = true;
    }

    /** Whether a copy from a chunk must not enter the world. */
    static boolean refuses(UUID id) {
        return TAKEN.contains(id);
    }

    static void hold(Entity entity) {
        Thing thing = new Thing();
        thing.entity = entity;
        THINGS.put(entity.getUUID(), thing);
    }

    /** Called for each entity chunk on its way to disk, both at a save and just before it unloads. */
    public static ChunkEntities<Entity> withoutHeld(ChunkEntities<Entity> chunk) {
        if (unwritten && fileFirst != null) {
            fileFirst.run();
        }
        List<Entity> all = chunk.getEntities().toList();
        for (Entity entity : all) {
            Thing thing = THINGS.get(entity.getUUID());
            if (thing != null && thing.entity == entity) {
                thing.last = nbt(entity);
            }
        }
        return new ChunkEntities<>(chunk.getPos(), all.stream().filter(e -> {
            Thing thing = THINGS.get(e.getUUID());
            return thing == null || thing.entity != e;
        }).toList());
    }

    private static CompoundTag nbt(Entity entity) {
        CompoundTag tag = new CompoundTag();
        entity.save(tag);
        return tag;
    }

    static ListTag taken() {
        ListTag list = new ListTag();
        TAKEN.forEach(id -> list.add(NbtUtils.createUUID(id)));
        return list;
    }

    static void readTaken(ListTag list) {
        list.forEach(id -> TAKEN.add(NbtUtils.loadUUID(id)));
    }

    static ListTag write() {
        unwritten = false;
        ListTag list = new ListTag();
        THINGS.values().removeIf(t -> t.entity != null && t.entity.isRemoved()
                && t.entity.getRemovalReason().shouldDestroy());
        THINGS.values().forEach(t -> list.add(
                t.entity == null || t.entity.isRemoved() ? t.last : nbt(t.entity)));
        return list;
    }

    static void read(ListTag list) {
        for (Tag tag : list) {
            Thing thing = new Thing();
            thing.last = (CompoundTag) tag;
            THINGS.put(thing.last.getUUID("UUID"), thing);
        }
    }

    /** Puts back what is not in the world and whose chunk runs entities. */
    static void restore(ServerLevel level) {
        for (Thing thing : THINGS.values()) {
            if (thing.entity != null && !thing.entity.isRemoved() || thing.last == null) {
                continue;
            }
            Entity made = EntityType.loadEntityRecursive(thing.last, level, e -> e);
            if (made != null && level.isPositionEntityTicking(made.blockPosition())
                    && level.areEntitiesLoaded(made.chunkPosition().toLong())
                    && level.tryAddFreshEntityWithPassengers(made)) {
                thing.entity = made;
            }
        }
    }

    private Held() {}
}
