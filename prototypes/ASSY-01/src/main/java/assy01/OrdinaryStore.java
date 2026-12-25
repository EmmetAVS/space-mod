package assy01;

import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The comparison of R6: the records kept only by the game's ordinary world save, written when it writes
 * and not before. Used with {@code -Dassy01.baseline=true}.
 */
public final class OrdinaryStore extends CraftStore {
    private static final class Data extends SavedData {
        CompoundTag records = new CompoundTag();

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.put("records", records.copy());
            return tag;
        }
    }

    private final Data data;

    public OrdinaryStore(MinecraftServer server) {
        super(null);
        data = server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, (tag, registries) -> {
            Data loaded = new Data();
            loaded.records = tag.getCompound("records");
            return loaded;
        }), "assy01_baseline");
    }

    @Override
    public void write(String name, CompoundTag tag) {
        data.records.put(name, tag.copy());
        data.setDirty();
    }

    @Override
    public CompoundTag read(String name) {
        return data.records.contains(name) ? data.records.getCompound(name).copy() : null;
    }

    @Override
    public void delete(String name) {
        data.records.remove(name);
        data.setDirty();
    }

    @Override
    public List<String> names() {
        return data.records.getAllKeys().stream().sorted().toList();
    }
}
