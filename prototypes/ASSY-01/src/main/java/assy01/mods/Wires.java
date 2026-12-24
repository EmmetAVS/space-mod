package assy01.mods;

import assy01.Fit;
import assy01.Turn;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.IOUtilities;

/**
 * Immersive Engineering's wires, which are in a saved data of the level and not in any block. A wire with
 * both ends on the structure goes with it; one that leaves it is cut and its coil dropped, as when a
 * player breaks a connector. Every change here can be made again without effect, so recovery just repeats
 * it.
 */
final class Wires {
    /** Wires carried: positions relative to the structure's origin. */
    private static final String KEPT = "ie_wires";
    /** Wires cut at assembly: positions in the world. */
    private static final String CUT = "ie_cut";
    private static final String[] ENDS = {"endA", "endB"};

    static boolean present() {
        return ModList.get().isLoaded("immersiveengineering");
    }

    static void capture(ServerLevel level, BlockPos origin, Set<BlockPos> positions, CompoundTag extras) {
        if (!present()) {
            return;
        }
        ListTag kept = new ListTag();
        ListTag cut = new ListTag();
        for (Object connection : touching(level, positions)) {
            CompoundTag wire = (CompoundTag) call(connection, "toNBT");
            if (positions.contains(end(wire, "endA")) && positions.contains(end(wire, "endB"))) {
                for (String end : ENDS) {
                    move(wire, end, end(wire, end).subtract(origin));
                }
                kept.add(wire);
            } else {
                cut.add(wire);
            }
        }
        if (!kept.isEmpty()) {
            extras.put(KEPT, kept);
        }
        if (!cut.isEmpty()) {
            extras.put(CUT, cut);
        }
    }

    /** Before the blocks are taken out: cuts what was listed and lets the network forget the connectors. */
    static void remove(ServerLevel level, BlockPos origin, List<BlockPos> positions, CompoundTag extras) {
        if (!present()) {
            return;
        }
        List<CompoundTag> wires = new ArrayList<>(absolute(extras, origin));
        extras.getList(CUT, Tag.TAG_COMPOUND).forEach(tag -> wires.add((CompoundTag) tag));
        Object network = network(level);
        for (CompoundTag wire : wires) {
            Object there = find(network, wire);
            if (there != null) {
                call(network, "removeConnection", there);
            }
        }
        Class<?> connectable = type("IImmersiveConnectable");
        for (BlockPos pos : positions) {
            Object entity = level.getBlockEntity(pos);
            if (connectable.isInstance(entity)) {
                call(network, "removeConnector", entity);
            }
        }
        call(network, "setDirty");
    }

    /** After the blocks are placed. */
    static void restore(ServerLevel level, BlockPos origin, CompoundTag extras) {
        if (!present() || extras.getList(KEPT, Tag.TAG_COMPOUND).isEmpty()) {
            return;
        }
        Object network = network(level);
        for (CompoundTag wire : absolute(extras, origin)) {
            if (find(network, wire) == null) {
                call(network, "addConnection", connection(wire));
            }
        }
        call(network, "setDirty");
    }

    /** The coils of the cut wires, at the end that was on the structure. */
    static List<Fit.Drop> cut(ServerLevel level, BlockPos origin, Set<BlockPos> positions, CompoundTag extras) {
        List<Fit.Drop> drops = new ArrayList<>();
        for (Tag tag : extras.getList(CUT, Tag.TAG_COMPOUND)) {
            CompoundTag wire = (CompoundTag) tag;
            BlockPos a = end(wire, "endA");
            drops.add(new Fit.Drop(positions.contains(a) ? a : end(wire, "endB"), coil(wire)));
        }
        return drops;
    }

    /** The carried wires, turned about the origin. Cut ones concern only where the structure was. */
    static CompoundTag turned(CompoundTag extras, Turn turn) {
        CompoundTag out = new CompoundTag();
        ListTag kept = new ListTag();
        for (Tag tag : extras.getList(KEPT, Tag.TAG_COMPOUND)) {
            CompoundTag wire = ((CompoundTag) tag).copy();
            for (String end : ENDS) {
                move(wire, end, turn.apply(end(wire, end)));
                String offset = end + "Offset";
                Class<?> utils = type("utils.WireUtils");
                Vec3 from = (Vec3) call(utils, "loadVec3", wire.get(offset));
                wire.put(offset, (Tag) call(utils, "storeVec3", turned(from, turn)));
            }
            kept.add(wire);
        }
        if (!kept.isEmpty()) {
            out.put(KEPT, kept);
        }
        return out;
    }

    private static Vec3 turned(Vec3 offset, Turn turn) {
        Vec3 from = offset.subtract(0.5, 0.5, 0.5);
        return along(turn.apply(Direction.EAST), from.x).add(along(turn.apply(Direction.UP), from.y))
                .add(along(turn.apply(Direction.SOUTH), from.z)).add(0.5, 0.5, 0.5);
    }

    private static Vec3 along(Direction direction, double length) {
        return Vec3.atLowerCornerOf(direction.getNormal()).scale(length);
    }

    /** Takes out the wires that lost an end in being turned, and gives their coils. */
    static List<Fit.Drop> loose(BlockPos origin, Set<BlockPos> local, CompoundTag extras) {
        List<Fit.Drop> drops = new ArrayList<>();
        ListTag wires = extras.getList(KEPT, Tag.TAG_COMPOUND);
        for (int i = wires.size() - 1; i >= 0; i--) {
            CompoundTag wire = wires.getCompound(i);
            BlockPos a = end(wire, "endA");
            BlockPos b = end(wire, "endB");
            if (!local.contains(a) || !local.contains(b)) {
                drops.add(new Fit.Drop(origin.offset(local.contains(a) ? a : b), coil(wire)));
                wires.remove(i);
            }
        }
        return drops;
    }

    /** Written with the chunks: the saved data is a file of its own. */
    static void flush(ServerLevel level) {
        if (present()) {
            level.getDataStorage().save();
            IOUtilities.waitUntilIOWorkerComplete();
        }
    }

    static String describe(ServerLevel level, Predicate<BlockPos> in, Iterable<BlockPos> box, BlockPos origin) {
        if (!present()) {
            return "";
        }
        Set<BlockPos> positions = new LinkedHashSet<>();
        box.forEach(pos -> positions.add(pos.immutable()));
        List<String> out = new ArrayList<>();
        for (Object connection : touching(level, positions)) {
            CompoundTag wire = (CompoundTag) call(connection, "toNBT");
            String a = end(wire, "endA").subtract(origin).toShortString();
            String b = end(wire, "endB").subtract(origin).toShortString();
            out.add(a.compareTo(b) <= 0 ? a + " - " + b : b + " - " + a);
        }
        return out.stream().sorted().toList().toString();
    }

    /** Each connection with an end at one of these positions, but for those a block makes within itself. */
    private static Set<Object> touching(ServerLevel level, Set<BlockPos> positions) {
        Object network = network(level);
        Set<Object> out = new LinkedHashSet<>();
        for (BlockPos pos : positions) {
            for (Object connection : at(network, pos)) {
                if (!(boolean) call(connection, "isInternal")) {
                    out.add(connection);
                }
            }
        }
        return out;
    }

    private static List<Object> at(Object network, BlockPos pos) {
        Object local = call(network, "getNullableLocalNet", pos);
        return local == null ? List.of() : new ArrayList<>((java.util.Collection<?>) call(local, "getConnections", pos));
    }

    private static Object find(Object network, CompoundTag wire) {
        Object wanted = connection(wire);
        return at(network, end(wire, "endA")).stream().filter(wanted::equals).findFirst().orElse(null);
    }

    private static List<CompoundTag> absolute(CompoundTag extras, BlockPos origin) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag tag : extras.getList(KEPT, Tag.TAG_COMPOUND)) {
            CompoundTag wire = ((CompoundTag) tag).copy();
            for (String end : ENDS) {
                move(wire, end, origin.offset(end(wire, end)));
            }
            out.add(wire);
        }
        return out;
    }

    private static BlockPos end(CompoundTag wire, String end) {
        return NbtUtils.readBlockPos(wire.getCompound(end), "position").orElseThrow();
    }

    private static void move(CompoundTag wire, String end, BlockPos to) {
        wire.getCompound(end).put("position", NbtUtils.writeBlockPos(to));
    }

    private static Object connection(CompoundTag wire) {
        try {
            return type("Connection").getConstructor(CompoundTag.class).newInstance(wire);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ItemStack coil(CompoundTag wire) {
        Object connection = connection(wire);
        try {
            Object type = connection.getClass().getField("type").get(connection);
            // Through the public class: the classes that implement it are not open to other modules.
            return (ItemStack) type("WireType").getMethod("getWireCoil", connection.getClass()).invoke(type, connection);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object network(Level level) {
        return call(type("GlobalWireNetwork"), "getNetwork", level);
    }

    private static Class<?> type(String name) {
        try {
            return Class.forName("blusunrize.immersiveengineering.api.wires." + name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The public method of this name that takes these arguments; static when {@code on} is a class. */
    private static Object call(Object on, String name, Object... arguments) {
        Class<?> owner = on instanceof Class<?> type ? type : on.getClass();
        for (Method method : owner.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != arguments.length) {
                continue;
            }
            boolean fits = true;
            for (int i = 0; i < arguments.length; i++) {
                fits &= method.getParameterTypes()[i].isInstance(arguments[i]);
            }
            if (fits) {
                try {
                    return method.invoke(on instanceof Class<?> ? null : on, arguments);
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new IllegalStateException(name + " failed", e);
                }
            }
        }
        throw new IllegalStateException("no method " + name + " on " + owner.getName());
    }

    private Wires() {}
}
