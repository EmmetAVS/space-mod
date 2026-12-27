package assy01;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
 * a client once, with the entity; after that only where it is and how it lies, in {@link Carry.Pose}.
 */
public final class CraftEntity extends Entity implements IEntityWithComplexSpawn {
    private static final Set<CraftEntity> ON_CLIENT = Collections.synchronizedSet(new LinkedHashSet<>());

    private int craft;
    private CraftLook look = CraftLook.NOTHING;
    private Solid solid;
    private double radius = 1;
    // Where it is and how it lies, as last heard: what it is solid at.
    private Vec3 place = Vec3.ZERO;
    private final Quaternionf facing = new Quaternionf();
    // Client: where it is drawn goes there over a few ticks, as VEH-01's does.
    private static final int SMOOTHING = 3;
    private final Quaternionf rotation = new Quaternionf();
    private final Quaternionf previousRotation = new Quaternionf();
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
        setLook(craft.look());
        follow(craft);
    }

    void follow(HeldCraft held) {
        place = held.place();
        facing.set(held.facing());
        moveTo(place.x, place.y, place.z);
    }

    private void setLook(CraftLook look) {
        this.look = look;
        solid = null;
        radius = solid().radius();
    }

    public int craft() {
        return craft;
    }

    /** How far from its place any of its boxes may be. */
    public double reach() {
        return radius;
    }

    public CraftLook look() {
        return look;
    }

    public Solid solid() {
        if (solid == null) {
            solid = new Solid(look);
        }
        return solid;
    }

    public Vec3 solidPlace() {
        return place;
    }

    public Quaternionf solidFacing() {
        return facing;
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

    /** One tick's part of the way to what was last heard. */
    public void smooth() {
        previousRotation.set(rotation);
        if (steps > 0) {
            setPos(position().lerp(place, 1.0 / steps));
            steps--;
        }
        if (turningSteps > 0) {
            rotation.slerp(facing, 1.0F / turningSteps);
            turningSteps--;
        }
    }

    /**
     * Client: it is now at {@code to}, lying so. A rider's craft is drawn there at once, as its rider is moved
     * at once; any other goes there over a few ticks.
     */
    public void receive(Vec3 to, Quaternionf attitude, boolean carried) {
        boolean moved = !to.equals(place);
        boolean turned = !attitude.equals(facing);
        place = to;
        facing.set(attitude);
        if (carried) {
            setPos(to);
            steps = 0;
        } else if (moved) {
            steps = SMOOTHING;
        }
        if (turned) {
            turningSteps = SMOOTHING;
        }
    }

    // The game's own position messages are rounded and come at their own time: Carry.Pose says it all.
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int ignored) {}

    /** The crafts in the client's level, which its player collides with. */
    public static Set<CraftEntity> onClient() {
        synchronized (ON_CLIENT) {
            return new LinkedHashSet<>(ON_CLIENT);
        }
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide) {
            ON_CLIENT.add(this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        ON_CLIENT.remove(this);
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
        buffer.writeVec3(place);
        buffer.writeQuaternion(facing);
        look.write(buffer);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        craft = buffer.readVarInt();
        place = buffer.readVec3();
        facing.set(buffer.readQuaternion());
        // Seen for the first time, it is already as it lies.
        setPos(place);
        rotation.set(facing);
        previousRotation.set(facing);
        setLook(CraftLook.read(buffer));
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
