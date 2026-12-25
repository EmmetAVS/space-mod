package assy01;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.slf4j.Logger;

/**
 * What a client is sent of a held craft, once, when it starts to see it: the block states, and of block
 * entity data only the few named things a renderer needs. Container contents are never among them (R7).
 * {@code middle} is the point of the local positions that the craft's position is.
 */
public record CraftLook(Vector3f middle, List<Cell> cells) {
    /** {@code data} is null unless there is something to draw from it. */
    public record Cell(BlockPos local, BlockState state, CompoundTag data) {}

    /**
     * The block entity that a model or a renderer asks about {@code cell}, holding only what was sent of it;
     * null if there is none to make. Vanilla's blocks, and Immersive Engineering's, whose big machines are one
     * model of which each block draws the piece that its block entity names.
     */
    public static BlockEntity standIn(Cell cell, BlockPos at, HolderLookup.Provider registries) {
        if (!(cell.state().getBlock() instanceof EntityBlock block) || !SHOWN.containsKey(namespace(cell.state()))) {
            return null;
        }
        BlockEntity entity = block.newBlockEntity(at, cell.state());
        if (entity != null && cell.data() != null) {
            try {
                entity.loadWithComponents(cell.data(), registries);
            } catch (RuntimeException e) {
                LOG.warn("cannot read what {} shows", cell.state(), e);
            }
        }
        return entity;
    }

    private static String namespace(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
    }

    public static final CraftLook NOTHING = new CraftLook(new Vector3f(), List.of());

    /**
     * The only block entity data that leaves the server, by the mod of the block: what signs, banners, heads
     * and pots show, and where in its machine a part of an Immersive Engineering multi-block is.
     */
    private static final Map<String, Set<String>> SHOWN = Map.of("minecraft", Set.of("front_text", "back_text",
            "is_waxed", "patterns", "profile", "note_block_sound", "sherds"), "immersiveengineering", Set.of("posInMB"));
    private static final Logger LOG = LogUtils.getLogger();

    public static CraftLook of(Contents contents) {
        var middle = Fit.middle(contents);
        List<Cell> cells = new ArrayList<>(contents.cells().size());
        for (Contents.Cell cell : contents.cells()) {
            CompoundTag shown = null;
            // A mod's own keys only: another mod may give the same name to anything.
            if (cell.data() != null) {
                for (String key : SHOWN.getOrDefault(namespace(cell.state()), Set.of())) {
                    if (cell.data().contains(key)) {
                        shown = shown == null ? new CompoundTag() : shown;
                        shown.put(key, cell.data().get(key).copy());
                    }
                }
            }
            cells.add(new Cell(cell.local(), cell.state(), shown));
        }
        return new CraftLook(new Vector3f((float) middle.x, (float) middle.y, (float) middle.z), cells);
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeVector3f(middle);
        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        cells.forEach(cell -> palette.putIfAbsent(cell.state(), palette.size()));
        buffer.writeVarInt(palette.size());
        palette.keySet().forEach(state -> buffer.writeVarInt(Block.getId(state)));
        buffer.writeVarInt(cells.size());
        for (Cell cell : cells) {
            buffer.writeVarInt(cell.local().getX());
            buffer.writeVarInt(cell.local().getY());
            buffer.writeVarInt(cell.local().getZ());
            // The low bit says that data follows.
            buffer.writeVarInt(palette.get(cell.state()) << 1 | (cell.data() == null ? 0 : 1));
            if (cell.data() != null) {
                buffer.writeNbt(cell.data());
            }
        }
    }

    public static CraftLook read(FriendlyByteBuf buffer) {
        Vector3f middle = buffer.readVector3f();
        BlockState[] palette = new BlockState[buffer.readVarInt()];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = Block.stateById(buffer.readVarInt());
        }
        int count = buffer.readVarInt();
        List<Cell> cells = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            BlockPos local = new BlockPos(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt());
            int state = buffer.readVarInt();
            cells.add(new Cell(local, palette[state >> 1], (state & 1) == 0 ? null : buffer.readNbt()));
        }
        return new CraftLook(middle, cells);
    }
}
