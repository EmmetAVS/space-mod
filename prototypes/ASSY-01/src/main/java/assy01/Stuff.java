package assy01;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Whether saved block entity data holds anything that would be lost if the block became an item. */
public final class Stuff {
    public static boolean holds(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            // An item stack, or a fluid or the like with its amount.
            if (compound.contains("id", Tag.TAG_STRING)
                    && (compound.contains("count", Tag.TAG_ANY_NUMERIC) || compound.contains("Count", Tag.TAG_ANY_NUMERIC)
                            || compound.getLong("amount") > 0)) {
                return true;
            }
            if (compound.contains("bees", Tag.TAG_LIST) && !compound.getList("bees", Tag.TAG_COMPOUND).isEmpty()) {
                return true;
            }
            for (String key : compound.getAllKeys()) {
                // What a banner or a sign carries is part of the block, and goes with its item.
                if (!key.equals("components") && holds(compound.get(key))) {
                    return true;
                }
                if (key.toLowerCase(java.util.Locale.ROOT).contains("energy") && compound.getLong(key) > 0) {
                    return true;
                }
            }
            CompoundTag components = compound.getCompound("components");
            return components.contains("minecraft:container") || components.contains("minecraft:bundle_contents");
        }
        return tag instanceof ListTag list && list.stream().anyMatch(Stuff::holds);
    }

    private Stuff() {}
}
