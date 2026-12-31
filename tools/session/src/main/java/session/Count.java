package session;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/** How many blocks of each kind and how many items there are in a box, those in containers and lying about included. */
public record Count(Map<String, Long> blocks, Map<String, Long> items) {
    static Count of(ServerLevel level, BoundingBox box) {
        Count out = new Count(new TreeMap<>(), new TreeMap<>());
        for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
            BlockState state = level.getBlockState(at);
            if (state.isAir()) {
                continue;
            }
            out.blocks.merge(state.toString(), 1L, Long::sum);
            var contents = level.getBlockEntity(at);
            if (contents != null) {
                out.walk(contents.saveWithoutMetadata(level.registryAccess()));
            }
        }
        for (Entity entity : level.getEntities((Entity) null, AABB.of(box),
                e -> !(e instanceof ServerPlayer))) {
            out.walk(entity.saveWithoutId(new CompoundTag()));
        }
        return out;
    }

    /** The same with what a player carries. */
    public Count with(ServerPlayer player) {
        Count out = new Count(new TreeMap<>(blocks), new TreeMap<>(items));
        CompoundTag saved = new CompoundTag();
        saved.put("Inventory", player.getInventory().save(new ListTag()));
        out.walk(saved);
        return out;
    }

    /** Everything that is saved with an ID and a count is a stack; a box may hold others. */
    private void walk(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            if (compound.contains("id", Tag.TAG_STRING) && compound.contains("count", Tag.TAG_ANY_NUMERIC)) {
                items.merge(compound.getString("id"), compound.getLong("count"), Long::sum);
            }
            compound.getAllKeys().forEach(key -> walk(compound.get(key)));
        } else if (tag instanceof ListTag list) {
            list.forEach(this::walk);
        }
    }

    /** What changed from {@code before} to this, one line each; empty if nothing did. */
    public List<String> since(Count before) {
        List<String> out = new ArrayList<>();
        compare(before.blocks, blocks, out);
        compare(before.items, items, out);
        return out;
    }

    private static void compare(Map<String, Long> before, Map<String, Long> now, List<String> out) {
        TreeSet<String> all = new TreeSet<>(before.keySet());
        all.addAll(now.keySet());
        for (String name : all) {
            long was = before.getOrDefault(name, 0L);
            long is = now.getOrDefault(name, 0L);
            if (was != is) {
                out.add(name + ": " + was + " before, " + is + " now");
            }
        }
    }
}
