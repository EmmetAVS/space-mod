package assy01;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

/**
 * What was taken out of the world. Cell, tick and event positions are relative to {@code origin},
 * which is where they were in {@code dimension}; block entity data may hold absolute positions there.
 * Cells are in order of y, z, x; ticks in the order they would have run.
 */
public record Contents(ResourceKey<Level> dimension, BlockPos origin, List<Cell> cells, List<Tick> ticks,
        List<Event> events, CompoundTag extras) {
    /** Without anything a mod keeps outside the blocks. */
    public Contents(ResourceKey<Level> dimension, BlockPos origin, List<Cell> cells, List<Tick> ticks,
            List<Event> events) {
        this(dimension, origin, cells, ticks, events, new CompoundTag());
    }

    /** {@code data} is the block entity's, without its position; null without one. */
    public record Cell(BlockPos local, BlockState state, CompoundTag data) {}

    /** A pending tick. {@code type} is a {@link Block} or a {@link Fluid}. */
    public record Tick(BlockPos local, Object type, int delay, int priority) {}

    /** A block event waiting for the next tick. */
    public record Event(BlockPos local, Block block, int id, int parameter) {}

    /** The cells, ticks and events at the local positions {@code keep} accepts. */
    public Contents only(java.util.function.Predicate<BlockPos> keep) {
        return new Contents(dimension, origin, cells.stream().filter(c -> keep.test(c.local)).toList(),
                ticks.stream().filter(t -> keep.test(t.local)).toList(),
                events.stream().filter(e -> keep.test(e.local)).toList(), extras);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", dimension.location().toString());
        tag.put("origin", NbtUtils.writeBlockPos(origin));
        Map<BlockState, Integer> palette = new HashMap<>();
        ListTag states = new ListTag();
        long[] places = new long[cells.size()];
        int[] indices = new int[cells.size()];
        ListTag entities = new ListTag();
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            places[i] = cell.local.asLong();
            indices[i] = palette.computeIfAbsent(cell.state, state -> {
                states.add(NbtUtils.writeBlockState(state));
                return states.size() - 1;
            });
            if (cell.data != null) {
                CompoundTag one = new CompoundTag();
                one.putLong("at", places[i]);
                one.put("data", cell.data);
                entities.add(one);
            }
        }
        tag.put("palette", states);
        tag.putLongArray("cells", places);
        tag.putIntArray("states", indices);
        tag.put("entities", entities);
        ListTag tickList = new ListTag();
        for (Tick tick : ticks) {
            CompoundTag one = new CompoundTag();
            one.putLong("at", tick.local.asLong());
            if (tick.type instanceof Block block) {
                one.putString("block", BuiltInRegistries.BLOCK.getKey(block).toString());
            } else {
                one.putString("fluid", BuiltInRegistries.FLUID.getKey((Fluid) tick.type).toString());
            }
            one.putInt("delay", tick.delay);
            one.putInt("priority", tick.priority);
            tickList.add(one);
        }
        tag.put("ticks", tickList);
        ListTag eventList = new ListTag();
        for (Event event : events) {
            CompoundTag one = new CompoundTag();
            one.putLong("at", event.local.asLong());
            one.putString("block", BuiltInRegistries.BLOCK.getKey(event.block).toString());
            one.putInt("id", event.id);
            one.putInt("parameter", event.parameter);
            eventList.add(one);
        }
        tag.put("events", eventList);
        tag.put("extras", extras);
        return tag;
    }

    /** @throws IllegalStateException if a block is not registered, so that nothing is silently lost */
    public static Contents load(CompoundTag tag, HolderLookup.Provider registries) {
        List<BlockState> palette = new ArrayList<>();
        for (Tag entry : tag.getList("palette", Tag.TAG_COMPOUND)) {
            CompoundTag state = (CompoundTag) entry;
            known(BuiltInRegistries.BLOCK, state.getString("Name"));
            palette.add(NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), state));
        }
        Map<Long, CompoundTag> data = new HashMap<>();
        for (Tag entry : tag.getList("entities", Tag.TAG_COMPOUND)) {
            data.put(((CompoundTag) entry).getLong("at"), ((CompoundTag) entry).getCompound("data"));
        }
        long[] places = tag.getLongArray("cells");
        int[] indices = tag.getIntArray("states");
        if (places.length != indices.length) {
            throw new IllegalStateException("cells and states differ in number");
        }
        List<Cell> cells = new ArrayList<>(places.length);
        for (int i = 0; i < places.length; i++) {
            cells.add(new Cell(BlockPos.of(places[i]), palette.get(indices[i]), data.get(places[i])));
        }
        List<Tick> ticks = new ArrayList<>();
        for (Tag entry : tag.getList("ticks", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) entry;
            Object type = one.contains("block") ? known(BuiltInRegistries.BLOCK, one.getString("block"))
                    : known(BuiltInRegistries.FLUID, one.getString("fluid"));
            ticks.add(new Tick(BlockPos.of(one.getLong("at")), type, one.getInt("delay"), one.getInt("priority")));
        }
        List<Event> events = new ArrayList<>();
        for (Tag entry : tag.getList("events", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) entry;
            events.add(new Event(BlockPos.of(one.getLong("at")), known(BuiltInRegistries.BLOCK, one.getString("block")),
                    one.getInt("id"), one.getInt("parameter")));
        }
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse(tag.getString("dimension")));
        BlockPos origin = NbtUtils.readBlockPos(tag, "origin").orElseThrow();
        return new Contents(dimension, origin, cells, ticks, events, tag.getCompound("extras"));
    }

    private static <T> T known(net.minecraft.core.Registry<T> registry, String id) {
        ResourceLocation key = ResourceLocation.parse(id);
        if (!registry.containsKey(key)) {
            throw new IllegalStateException("unknown " + registry.key().location().getPath() + " " + id);
        }
        return registry.get(key);
    }
}
