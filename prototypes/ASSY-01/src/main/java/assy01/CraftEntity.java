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
import net.minecraft.world.phys.Vec3;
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
    // Client: where it is drawn goes to what was last received over a few ticks, as VEH-01's does.
    private static final int SMOOTHING = 3;
    private final Quaternionf rotation = new Quaternionf();
    private final Quaternionf previousRotation = new Quaternionf();
    private Vec3 target;
    private int steps;
    private int turningSteps;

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

    /** The attitude to draw, between the last tick's and this one's. */
    public Quaternionf drawnAttitude(float partialTick) {
        return new Quaternionf(previousRotation).slerp(rotation, partialTick);
    }

    @Override
    public void tick() {
        if (level().isClientSide) {
            smooth();
        } else {
            super.tick();
        }
    }

    /** One tick's part of the way to what was last received. */
    public void smooth() {
        previousRotation.set(rotation);
        if (steps > 0) {
            setPos(position().lerp(target, 1.0 / steps));
            steps--;
        }
        if (turningSteps > 0) {
            rotation.slerp(attitude(), 1.0F / turningSteps);
            turningSteps--;
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int ignored) {
        target = new Vec3(x, y, z);
        steps = SMOOTHING;
    }

    // A packet that only turns passes these back to lerpTo: a move still under way goes on.
    @Override
    public double lerpTargetX() {
        return steps > 0 ? target.x : getX();
    }

    @Override
    public double lerpTargetY() {
        return steps > 0 ? target.y : getY();
    }

    @Override
    public double lerpTargetZ() {
        return steps > 0 ? target.z : getZ();
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (!ATTITUDE.equals(key) || !level().isClientSide) {
            return;
        }
        // A craft seen for the first time is already as it lies.
        if (tickCount == 0) {
            rotation.set(attitude());
            previousRotation.set(rotation);
        } else {
            turningSteps = SMOOTHING;
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        // It is drawn anywhere between the last tick's place and this one's.
        return new AABB(position(), new Vec3(xo, yo, zo)).inflate(radius);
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
