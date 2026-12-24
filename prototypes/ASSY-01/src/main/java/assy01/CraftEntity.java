package assy01;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import org.joml.Quaternionf;

/**
 * The held craft as the world shows it. Made from the record, and never saved in a chunk. Its blocks go to
 * a client once, with the entity; after that only where it is and how it lies.
 */
public final class CraftEntity extends Entity implements IEntityWithComplexSpawn {
    private static final EntityDataAccessor<Quaternionf> ATTITUDE =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.QUATERNION);

    private int craft;
    private CraftLook look = CraftLook.NOTHING;
    private double radius = 1;

    public CraftEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    CraftEntity(Level level, HeldCraft craft) {
        this(Assy01.CRAFT.get(), level);
        this.craft = craft.id;
        setLook(CraftLook.of(craft.contents));
        follow(craft);
    }

    void follow(HeldCraft held) {
        moveTo(held.center.x, held.center.y, held.center.z);
        entityData.set(ATTITUDE, new Quaternionf(held.attitude));
    }

    private void setLook(CraftLook look) {
        this.look = look;
        double farthest = 0;
        for (CraftLook.Cell cell : look.cells()) {
            farthest = Math.max(farthest, look.middle().distanceSquared(cell.local().getX() + 0.5F,
                    cell.local().getY() + 0.5F, cell.local().getZ() + 0.5F));
        }
        radius = Math.sqrt(farthest) + 1;
    }

    public int craft() {
        return craft;
    }

    public CraftLook look() {
        return look;
    }

    public Quaternionf attitude() {
        return entityData.get(ATTITUDE);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return new AABB(position(), position()).inflate(radius);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(craft);
        look.write(buffer);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        craft = buffer.readVarInt();
        setLook(CraftLook.read(buffer));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ATTITUDE, new Quaternionf());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean isPickable() {
        return false;
    }
}
