package assy01.census;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A count of everything that must not change in number: blocks by state, items by kind and data
 * (those inside other items too), and fluid and energy. It reads the world, and held crafts from
 * their saved form, with code of its own: nothing here uses the classes that do the moving, so that a
 * mistake there cannot hide itself here.
 */
public final class Census {
    public final Map<String, Long> blocks = new TreeMap<>();
    public final Map<String, Long> items = new TreeMap<>();
    /** Fluids and whatever else is saved as an id with an amount. */
    public final Map<String, Long> substances = new TreeMap<>();
    public final Map<String, Long> energy = new TreeMap<>();

    /** The blocks of these chunks, with their block entities. */
    public Census chunks(ServerLevel level, Collection<ChunkPos> chunks) {
        for (ChunkPos c : chunks) {
            LevelChunk chunk = level.getChunk(c.x, c.z);
            for (LevelChunkSection section : chunk.getSections()) {
                if (section.hasOnlyAir()) {
                    continue;
                }
                section.getStates().count((state, count) -> {
                    if (!state.isAir()) {
                        blocks.merge(state.toString(), (long) count, Long::sum);
                    }
                });
            }
            for (BlockPos pos : List.copyOf(chunk.getBlockEntitiesPos())) {
                CompoundTag data = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
                if (data == null) {
                    throw new IllegalStateException("census cannot read the block entity at " + pos.toShortString());
                }
                walk(data, null);
            }
        }
        return this;
    }

    /** Dropped items and every other entity in these chunks that carries something; players apart. */
    public Census entities(ServerLevel level, Collection<ChunkPos> chunks) {
        for (Entity entity : level.getAllEntities()) {
            if (entity != null && !(entity instanceof ServerPlayer) && chunks.contains(entity.chunkPosition())) {
                walk(entity.saveWithoutId(new CompoundTag()), null);
            }
        }
        return this;
    }

    /** A player's inventory, ender chest and the stack held by the pointer. */
    public Census player(ServerPlayer player) {
        CompoundTag data = player.saveWithoutId(new CompoundTag());
        data.remove("RootVehicle");
        walk(data, null);
        if (!player.containerMenu.getCarried().isEmpty()) {
            walk(player.containerMenu.getCarried().save(player.registryAccess()), null);
        }
        return this;
    }

    /** Whatever is in this saved data, such as an item stack's. */
    public Census saved(Tag tag) {
        walk(tag, null);
        return this;
    }

    /** A held craft, from the NBT it is saved as. */
    public Census craft(HolderGetter<Block> lookup, CompoundTag craft) {
        ListTag palette = craft.getList("palette", Tag.TAG_COMPOUND);
        for (int index : craft.getIntArray("states")) {
            BlockState state = NbtUtils.readBlockState(lookup, palette.getCompound(index));
            if (!state.isAir()) {
                blocks.merge(state.toString(), 1L, Long::sum);
            }
        }
        for (Tag entry : craft.getList("entities", Tag.TAG_COMPOUND)) {
            walk(((CompoundTag) entry).getCompound("data"), null);
        }
        return this;
    }

    /** A held craft, from its file. */
    public Census craftFile(ServerLevel level, Path file) {
        try {
            return craft(level.registryAccess().lookupOrThrow(Registries.BLOCK),
                    NbtIo.readCompressed(Files.newInputStream(file), NbtAccounter.unlimitedHeap()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void walk(Tag tag, String key) {
        if (tag instanceof CompoundTag compound) {
            stack(compound);
            for (String name : compound.getAllKeys()) {
                // Under a key that speaks of energy, whatever is "stored" is energy.
                walk(compound.get(name), key != null && key.toLowerCase(Locale.ROOT).contains("energy")
                        && !name.toLowerCase(Locale.ROOT).contains("energy") ? key + "/" + name : name);
            }
        } else if (tag instanceof ListTag list) {
            list.forEach(element -> walk(element, key));
        } else if (tag instanceof NumericTag number && key != null
                && key.toLowerCase(Locale.ROOT).contains("energy")) {
            energy.merge(key, number.getAsLong(), Long::sum);
        }
    }

    private void stack(CompoundTag compound) {
        if (!compound.contains("id", Tag.TAG_STRING)) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(compound.getString("id"));
        if (id == null) {
            return;
        }
        String components = compound.contains("components") ? compound.getCompound("components").toString() : "";
        if (compound.contains("amount", Tag.TAG_ANY_NUMERIC)) {
            substances.merge(id + components, compound.getLong("amount"), Long::sum);
            return;
        }
        boolean counted = compound.contains("count", Tag.TAG_ANY_NUMERIC) || compound.contains("Count", Tag.TAG_ANY_NUMERIC);
        if (counted && BuiltInRegistries.ITEM.containsKey(id)) {
            long count = compound.contains("count") ? compound.getLong("count") : compound.getLong("Count");
            if (count != 0) {
                items.merge(id + components, count, Long::sum);
            }
        }
    }

    /** Both counts together. */
    public Census plus(Census other) {
        Census out = new Census();
        for (Census one : new Census[] {this, other}) {
            one.blocks.forEach((key, n) -> out.blocks.merge(key, n, Long::sum));
            one.items.forEach((key, n) -> out.items.merge(key, n, Long::sum));
            one.substances.forEach((key, n) -> out.substances.merge(key, n, Long::sum));
            one.energy.forEach((key, n) -> out.energy.merge(key, n, Long::sum));
        }
        return out;
    }

    /** What {@code after} has more than this count. */
    public Census since(Census after) {
        Census out = new Census();
        minus(after.blocks, blocks, out.blocks);
        minus(after.items, items, out.items);
        minus(after.substances, substances, out.substances);
        minus(after.energy, energy, out.energy);
        return out;
    }

    private static void minus(Map<String, Long> a, Map<String, Long> b, Map<String, Long> out) {
        a.forEach((key, n) -> {
            long left = n - b.getOrDefault(key, 0L);
            if (left != 0) {
                out.put(key, left);
            }
        });
    }

    /** One line for each difference; empty when the two counts are equal. */
    public List<String> difference(Census after) {
        List<String> out = new ArrayList<>();
        difference("block", blocks, after.blocks, out);
        difference("item", items, after.items, out);
        difference("substance", substances, after.substances, out);
        difference("energy", energy, after.energy, out);
        return out;
    }

    private static void difference(String kind, Map<String, Long> before, Map<String, Long> after, List<String> out) {
        TreeMap<String, Long> keys = new TreeMap<>(before);
        after.forEach(keys::putIfAbsent);
        for (String key : keys.keySet()) {
            long a = before.getOrDefault(key, 0L);
            long b = after.getOrDefault(key, 0L);
            if (a != b) {
                out.add(kind + " " + key + ": " + a + " -> " + b);
            }
        }
    }

    public String summary() {
        return blocks.values().stream().mapToLong(Long::longValue).sum() + " blocks, "
                + items.values().stream().mapToLong(Long::longValue).sum() + " items, "
                + substances.values().stream().mapToLong(Long::longValue).sum() + " substance, "
                + energy.values().stream().mapToLong(Long::longValue).sum() + " energy";
    }

    /** To carry a count from one server run to the next. */
    public net.minecraft.nbt.CompoundTag write() {
        var out = new net.minecraft.nbt.CompoundTag();
        out.put("blocks", counts(blocks));
        out.put("items", counts(items));
        out.put("substances", counts(substances));
        out.put("energy", counts(energy));
        return out;
    }

    public static Census read(net.minecraft.nbt.CompoundTag from) {
        Census out = new Census();
        counts(from.getCompound("blocks"), out.blocks);
        counts(from.getCompound("items"), out.items);
        counts(from.getCompound("substances"), out.substances);
        counts(from.getCompound("energy"), out.energy);
        return out;
    }

    private static net.minecraft.nbt.CompoundTag counts(java.util.Map<String, Long> counts) {
        var out = new net.minecraft.nbt.CompoundTag();
        counts.forEach(out::putLong);
        return out;
    }

    private static void counts(net.minecraft.nbt.CompoundTag from, java.util.Map<String, Long> into) {
        from.getAllKeys().forEach(key -> into.put(key, from.getLong(key)));
    }
}
