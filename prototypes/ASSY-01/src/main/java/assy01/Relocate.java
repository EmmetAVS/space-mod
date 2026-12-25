package assy01;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Absolute positions inside saved data, found by search. One that points at a block of the structure
 * is moved with it. The forms searched for are those the game and the four tested mods write: an int
 * array of three, a compound of x, y and z, and a long under a name that says it is a position.
 */
public final class Relocate {
    /** The same contents, taken to begin at {@code origin} in {@code dimension}. */
    public static Contents move(Contents contents, ResourceKey<Level> dimension, BlockPos origin) {
        return move(contents, dimension, origin, Turn.NONE);
    }

    /** The same, turned about the origin: cells, states, ticks, events and positions inside data. */
    public static Contents move(Contents contents, ResourceKey<Level> dimension, BlockPos origin, Turn turn) {
        Set<BlockPos> structure = new HashSet<>();
        contents.cells().forEach(cell -> structure.add(contents.origin().offset(cell.local())));
        UnaryOperator<BlockPos> moved = pos -> structure.contains(pos)
                ? origin.offset(turn.apply(pos.subtract(contents.origin()))) : null;
        String from = contents.dimension().location().toString();
        String to = dimension.location().toString();
        List<Contents.Cell> cells = contents.cells().stream().map(cell -> new Contents.Cell(turn.apply(cell.local()),
                Turning.turn(cell.state(), turn),
                cell.data() == null ? null : positions(cell.data(), moved, from, to))).toList();
        List<Contents.Tick> ticks = contents.ticks().stream()
                .map(t -> new Contents.Tick(turn.apply(t.local()), t.type(), t.delay(), t.priority())).toList();
        List<Contents.Event> events = contents.events().stream()
                .map(e -> new Contents.Event(turn.apply(e.local()), e.block(), e.id(), e.parameter())).toList();
        if (!turn.equals(Turn.NONE)) {
            cells = assy01.mods.Modded.turned(cells, origin, turn);
        }
        return new Contents(dimension, origin.immutable(), cells, ticks, events,
                assy01.mods.Modded.turned(contents.extras(), turn));
    }

    /** A copy of the data with every position {@code moved} gives another one replaced. */
    public static CompoundTag positions(CompoundTag data, UnaryOperator<BlockPos> moved, String from, String to) {
        CompoundTag copy = data.copy();
        compound(copy, moved, from, to);
        return copy;
    }

    private static void compound(CompoundTag tag, UnaryOperator<BlockPos> moved, String from, String to) {
        for (String key : List.copyOf(tag.getAllKeys())) {
            Tag value = tag.get(key);
            if (value instanceof CompoundTag inner) {
                if (xyz(inner, "x", "y", "z", moved) || xyz(inner, "X", "Y", "Z", moved)) {
                    // A lodestone compass and the like name the dimension next to the position.
                    if (inner.getString("dimension").equals(from)) {
                        inner.putString("dimension", to);
                    }
                }
                // Create names a kinetic network by the position of its source.
                if (key.equals("Network") && inner.contains("Id", Tag.TAG_LONG)) {
                    BlockPos source = moved.apply(BlockPos.of(inner.getLong("Id")));
                    if (source != null) {
                        inner.putLong("Id", source.asLong());
                    }
                }
                compound(inner, moved, from, to);
            } else if (value instanceof ListTag list) {
                list(list, key, moved, from, to);
            } else {
                Tag changed = leaf(value, key, moved);
                if (changed != null) {
                    tag.put(key, changed);
                    if (tag.getString("dimension").equals(from)) {
                        tag.putString("dimension", to);
                    }
                }
            }
        }
    }

    private static void list(ListTag list, String key, UnaryOperator<BlockPos> moved, String from, String to) {
        for (int i = 0; i < list.size(); i++) {
            Tag value = list.get(i);
            if (value instanceof CompoundTag inner) {
                if (!xyz(inner, "x", "y", "z", moved)) {
                    xyz(inner, "X", "Y", "Z", moved);
                }
                compound(inner, moved, from, to);
            } else if (value instanceof ListTag inner) {
                list(inner, key, moved, from, to);
            } else {
                Tag changed = leaf(value, key, moved);
                if (changed != null) {
                    list.set(i, changed);
                }
            }
        }
    }

    private static Tag leaf(Tag value, String key, UnaryOperator<BlockPos> moved) {
        if (value instanceof IntArrayTag array && array.size() == 3) {
            int[] a = array.getAsIntArray();
            BlockPos to = moved.apply(new BlockPos(a[0], a[1], a[2]));
            return to == null ? null : new IntArrayTag(new int[] {to.getX(), to.getY(), to.getZ()});
        }
        if (value instanceof LongTag number && key.toLowerCase(Locale.ROOT).contains("pos")) {
            BlockPos to = moved.apply(BlockPos.of(number.getAsLong()));
            return to == null ? null : LongTag.valueOf(to.asLong());
        }
        return null;
    }

    private static boolean xyz(CompoundTag tag, String x, String y, String z, UnaryOperator<BlockPos> moved) {
        if (!(tag.contains(x, Tag.TAG_INT) && tag.contains(y, Tag.TAG_INT) && tag.contains(z, Tag.TAG_INT))) {
            return false;
        }
        BlockPos to = moved.apply(new BlockPos(tag.getInt(x), tag.getInt(y), tag.getInt(z)));
        if (to == null) {
            return false;
        }
        tag.putInt(x, to.getX());
        tag.putInt(y, to.getY());
        tag.putInt(z, to.getZ());
        return true;
    }

    private Relocate() {}
}
