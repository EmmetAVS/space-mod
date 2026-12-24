package assy01;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** The held craft as the world shows it. Made from the record, and never saved in a chunk. */
public final class CraftEntity extends Entity {
    private int craft;

    public CraftEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    CraftEntity(Level level, HeldCraft craft) {
        this(Assy01.CRAFT.get(), level);
        this.craft = craft.id;
        follow(craft);
    }

    void follow(HeldCraft held) {
        moveTo(held.center.x, held.center.y, held.center.z);
    }

    public int craft() {
        return craft;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean isPickable() {
        return false;
    }
}
