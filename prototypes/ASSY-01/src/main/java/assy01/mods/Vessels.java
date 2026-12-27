package assy01.mods;

import assy01.Contents;
import assy01.Turn;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;

/**
 * Create's fluid tanks and item vaults of several blocks. One block, the lowest corner, is the controller:
 * it holds the size and a tank's fluid, and the others name it. A turn takes another block to that corner.
 * Left as it was, the multi-block looks for its parts in the wrong direction, and breaking one of them
 * loses the fluid it does not find.
 *
 * <p>Upright, the controller's part passes to the new lowest corner. On its side the old shape is none
 * Create can have: the blocks are parted, a tank's fluid shared between them, and Create joins what it can.
 */
final class Vessels {
    private static final Set<String> KINDS =
            Set.of("create:fluid_tank", "create:creative_fluid_tank", "create:item_vault");
    /** What belongs to the block and not to its place in the multi-block. */
    private static final List<String> OWN = List.of("Inventory", "LastKnownPos", "id");

    static List<Contents.Cell> turned(List<Contents.Cell> cells, BlockPos origin, Turn turn) {
        Map<BlockPos, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < cells.size(); i++) {
            CompoundTag data = cells.get(i).data();
            if (data == null || !KINDS.contains(data.getString("id"))) {
                continue;
            }
            BlockPos at = origin.offset(cells.get(i).local());
            BlockPos controller = NbtUtils.readBlockPos(data, "Controller").orElse(at);
            groups.computeIfAbsent(controller, key -> new ArrayList<>()).add(i);
        }
        List<Contents.Cell> out = new ArrayList<>(cells);
        groups.forEach((controller, members) -> {
            if (members.size() < 2) {
                return;
            }
            if (turn.upright()) {
                handOver(out, origin, controller, members);
            } else {
                part(out, origin, controller, members);
            }
        });
        return out;
    }

    private static void handOver(List<Contents.Cell> cells, BlockPos origin, BlockPos controller, List<Integer> members) {
        int old = members.stream().filter(i -> origin.offset(cells.get(i).local()).equals(controller)).findFirst()
                .orElse(-1);
        int lowest = members.stream().min(Comparator.<Integer>comparingInt(i -> cells.get(i).local().getY())
                .thenComparingInt(i -> cells.get(i).local().getX())
                .thenComparingInt(i -> cells.get(i).local().getZ())).orElseThrow();
        if (old < 0 || old == lowest) {
            return;
        }
        CompoundTag held = cells.get(old).data();
        CompoundTag corner = cells.get(lowest).data();
        set(cells, old, swapped(held, corner));
        set(cells, lowest, swapped(corner, held));
        BlockPos at = origin.offset(cells.get(lowest).local());
        for (int i : members) {
            CompoundTag data = cells.get(i).data().copy();
            if (i == lowest) {
                data.remove("Controller");
            } else {
                data.put("Controller", NbtUtils.writeBlockPos(at));
            }
            set(cells, i, data);
        }
    }

    /** {@code own} data with everything about the place in the multi-block taken from {@code place}. */
    private static CompoundTag swapped(CompoundTag own, CompoundTag place) {
        CompoundTag out = place.copy();
        for (String key : OWN) {
            out.remove(key);
            if (own.contains(key)) {
                out.put(key, own.get(key).copy());
            }
        }
        return out;
    }

    private static void part(List<Contents.Cell> cells, BlockPos origin, BlockPos controller, List<Integer> members) {
        CompoundTag held = members.stream().filter(i -> origin.offset(cells.get(i).local()).equals(controller))
                .map(i -> cells.get(i).data()).findFirst().orElse(null);
        if (held == null) {
            return;
        }
        CompoundTag fluid = held.getCompound("TankContent").getCompound("Fluid");
        int total = fluid.getInt("amount");
        int share = total / members.size();
        int over = total % members.size();
        for (int k = 0; k < members.size(); k++) {
            CompoundTag data = cells.get(members.get(k)).data().copy();
            data.remove("Controller");
            data.putInt("Size", 1);
            data.putInt(data.getString("id").equals("create:item_vault") ? "Length" : "Height", 1);
            if (held.contains("TankContent")) {
                CompoundTag content = held.getCompound("TankContent").copy();
                int amount = share + (k < over ? 1 : 0);
                if (amount == 0) {
                    content.remove("Fluid");
                } else {
                    content.getCompound("Fluid").putInt("amount", amount);
                }
                data.put("TankContent", content);
                data.putBoolean("Window", held.getBoolean("Window"));
            }
            // Create looks for neighbours to join once the block is in the world.
            data.putBoolean("Uninitialized", true);
            set(cells, members.get(k), data);
        }
    }

    private static void set(List<Contents.Cell> cells, int i, CompoundTag data) {
        cells.set(i, new Contents.Cell(cells.get(i).local(), cells.get(i).state(), data));
    }

    private Vessels() {}
}
