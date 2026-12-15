package veh01;

import java.util.List;
import java.util.UUID;

import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;

/**
 * A craft made of captured blocks: one entity, its blocks sent once as spawn data. The server moves
 * it from a {@link CraftMotion}; clients follow either position packets (S1) or the description (S2).
 */
public class CraftEntity extends Entity implements IEntityWithComplexSpawn {
    private static final Logger LOG = LogUtils.getLogger();
    private static final EntityDataAccessor<Quaternionf> ROTATION =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.QUATERNION);
    /** Seat number to passenger UUID. */
    private static final EntityDataAccessor<CompoundTag> SEATS =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> MOTION =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> MOTION_TICKS =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DESCRIBED =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.BOOLEAN);

    /** Ticks between sends of the tick count in S2. */
    private static final int TICKS_BETWEEN_SYNCS = 20;
    private static final int LERP_STEPS = 3;
    private static final int DEMO_PHASE_TICKS = 200;
    static final double DEMO_SPEED = 40;
    static final double DEMO_SPIN_DEGREES = 10;
    private static final String[] DEMO_PHASES = {"still", "forward", "back", "yaw", "pitch", "roll"};

    private CraftBlocks blocks;
    private int number;

    // Server.
    private CraftMotion motion;
    private int motionTicks;
    private int pendingSeat = -1;
    private int demoTick = -1;
    private Quaterniond demoRotation;

    // Both sides: the rotation at the previous and current tick.
    private final Quaterniond rotation = new Quaterniond();
    private final Quaterniond previousRotation = new Quaterniond();

    // Client, S1: blending towards what was last received.
    private Vec3 lerpTarget;
    private int lerpSteps;
    private final Quaterniond rotationTarget = new Quaterniond();
    private int rotationSteps;

    // Client, S2: the client's own count of ticks, and what it believes the server's to be.
    private CraftMotion clientMotion;
    private double clientTicks;
    private double serverTicks;
    private boolean serverTicksArrived;

    public CraftEntity(EntityType<? extends CraftEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** A server-side craft whose reference point is at {@code position}, not yet added to the level. */
    public static CraftEntity create(Level level, CraftBlocks blocks, Vector3d position, int number) {
        CraftEntity craft = new CraftEntity(Veh01.CRAFT.get(), level);
        craft.blocks = blocks;
        craft.number = number;
        craft.setMotion(CraftMotion.still(position, new Quaterniond()));
        craft.setPos(position.x, position.y, position.z);
        craft.previousRotation.set(craft.rotation);
        return craft;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ROTATION, new Quaternionf());
        builder.define(SEATS, new CompoundTag());
        builder.define(MOTION, new CompoundTag());
        builder.define(MOTION_TICKS, 0);
        builder.define(DESCRIBED, false);
    }

    public CraftBlocks blocks() {
        return blocks;
    }

    public int number() {
        return number;
    }

    public CraftMotion motion() {
        return motion;
    }

    public int motionTicks() {
        return motionTicks;
    }

    /** Whether clients compute the pose from the description (S2) rather than follow packets (S1). */
    public boolean described() {
        return entityData.get(DESCRIBED);
    }

    public void setDescribed(boolean described) {
        entityData.set(DESCRIBED, described);
        entityData.set(MOTION_TICKS, motionTicks);
    }

    /** The motion epoch a client or server currently holds; used to split recordings. */
    public int epoch() {
        return motion != null ? motion.epoch() : entityData.get(MOTION).getInt("epoch");
    }

    /** The motion description as synced to this side, or null before it arrives. */
    public CraftMotion syncedMotion() {
        CompoundTag tag = entityData.get(MOTION);
        return tag.isEmpty() ? null : CraftMotion.fromTag(tag);
    }

    /** The rotation blended between the previous and current tick. */
    public Quaterniond rotation(float partialTick) {
        return new Quaterniond(previousRotation).slerp(rotation, partialTick);
    }

    /** The pose blended between the previous and current tick, the same way the camera is. */
    public CraftPose pose(float partialTick) {
        Vec3 p = getPosition(partialTick);
        return new CraftPose(new Vector3d(p.x, p.y, p.z), rotation(partialTick), blocks.ref());
    }

    public CraftPose pose() {
        return new CraftPose(new Vector3d(getX(), getY(), getZ()), new Quaterniond(rotation), blocks.ref());
    }

    // Motion.

    public void setMotion(CraftMotion newMotion) {
        motion = newMotion;
        motionTicks = 0;
        rotation.set(newMotion.rotationAt(0));
        entityData.set(MOTION, newMotion.toTag());
        entityData.set(MOTION_TICKS, 0);
        entityData.set(ROTATION, new Quaternionf(rotation));
    }

    public void setVelocity(Vector3d velocity) {
        demoTick = -1;
        setMotion(motion.reanchor(motionTicks, velocity, motion.axis(), motion.rate()));
    }

    public void setSpin(Vector3d axis, double degreesPerSecond) {
        demoTick = -1;
        setMotion(motion.reanchor(motionTicks, motion.velocity(), axis, Math.toRadians(degreesPerSecond)));
    }

    public void orient(Quaterniond newRotation) {
        demoTick = -1;
        setMotion(motion.reoriented(motionTicks, newRotation));
    }

    public void stopMoving() {
        demoTick = -1;
        setMotion(motion.reanchor(motionTicks, new Vector3d(), motion.axis(), 0));
    }

    /** Runs the fixed sequence of ten-second phases used in the test session. */
    public void startDemo() {
        stopMoving();
        demoRotation = new Quaterniond(rotation);
        demoTick = 0;
    }

    public boolean demoRunning() {
        return demoTick >= 0;
    }

    private void stepDemo() {
        if (demoTick % DEMO_PHASE_TICKS == 0) {
            int phase = demoTick / DEMO_PHASE_TICKS;
            double spin = Math.toRadians(DEMO_SPIN_DEGREES);
            Vector3d still = new Vector3d();
            // The craft's own axes, so that pitch and roll are pitch and roll after the yaw phase.
            Vector3d x = rotation.transform(new Vector3d(1, 0, 0));
            Vector3d y = rotation.transform(new Vector3d(0, 1, 0));
            Vector3d z = rotation.transform(new Vector3d(0, 0, 1));
            String name = phase < DEMO_PHASES.length ? DEMO_PHASES[phase] : "end";
            switch (name) {
                case "forward" -> setMotion(motion.reanchor(motionTicks, new Vector3d(DEMO_SPEED, 0, 0), y, 0));
                case "back" -> setMotion(motion.reanchor(motionTicks, new Vector3d(-DEMO_SPEED, 0, 0), y, 0));
                case "yaw" -> setMotion(motion.reanchor(motionTicks, still, y, spin));
                case "pitch" -> setMotion(motion.reanchor(motionTicks, still, x, spin));
                case "roll" -> setMotion(motion.reanchor(motionTicks, still, z, spin));
                case "end" -> setMotion(motion.reanchor(motionTicks, still, y, 0).reoriented(0, demoRotation));
                default -> setMotion(motion.reanchor(motionTicks, still, y, 0));
            }
            LOG.info("VEH01_DEMO craft={} phase={} time_ms={}", number, name, System.currentTimeMillis());
            if (name.equals("end")) {
                demoTick = -1;
                return;
            }
        }
        demoTick++;
    }

    @Override
    public void tick() {
        // No super.tick(): the craft needs no fluid, portal or block scans.
        firstTick = false;
        if (blocks == null) {
            return;
        }
        previousRotation.set(rotation);
        if (level().isClientSide) {
            clientTick();
            return;
        }
        if (demoTick >= 0) {
            stepDemo();
        }
        motionTicks++;
        Vector3d p = motion.positionAt(motionTicks);
        setPos(p.x, p.y, p.z);
        rotation.set(motion.rotationAt(motionTicks));
        entityData.set(ROTATION, new Quaternionf(rotation));
        if (described() && motionTicks % TICKS_BETWEEN_SYNCS == 0) {
            entityData.set(MOTION_TICKS, motionTicks);
        }
    }

    private void clientTick() {
        if (described() && clientMotion != null) {
            if (serverTicksArrived) {
                serverTicksArrived = false;
            } else {
                serverTicks++;
            }
            clientTicks++;
            double error = serverTicks - clientTicks;
            clientTicks += Math.abs(error) > 10 ? error : Math.clamp(error, -0.1, 0.1);
            Vector3d p = clientMotion.positionAt(clientTicks);
            setPos(p.x, p.y, p.z);
            rotation.set(clientMotion.rotationAt(clientTicks));
            return;
        }
        if (lerpSteps > 0) {
            Vec3 next = position().add(lerpTarget.subtract(position()).scale(1.0 / lerpSteps));
            setPos(next.x, next.y, next.z);
            lerpSteps--;
        }
        if (rotationSteps > 0) {
            rotation.slerp(rotationTarget, 1.0 / rotationSteps);
            rotationSteps--;
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpTarget = new Vec3(x, y, z);
        lerpSteps = LERP_STEPS;
    }

    // Rotation-only packets pass these back to lerpTo; keep a blend that is still under way.
    @Override
    public double lerpTargetX() {
        return lerpSteps > 0 ? lerpTarget.x : getX();
    }

    @Override
    public double lerpTargetY() {
        return lerpSteps > 0 ? lerpTarget.y : getY();
    }

    @Override
    public double lerpTargetZ() {
        return lerpSteps > 0 ? lerpTarget.z : getZ();
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (!level().isClientSide) {
            return;
        }
        if (ROTATION.equals(key)) {
            rotationTarget.set(entityData.get(ROTATION)).normalize();
            rotationSteps = LERP_STEPS;
        } else if (MOTION.equals(key) && !entityData.get(MOTION).isEmpty()) {
            CraftMotion received = CraftMotion.fromTag(entityData.get(MOTION));
            if (clientMotion == null || clientMotion.epoch() != received.epoch()) {
                clientMotion = received;
                serverTicks = entityData.get(MOTION_TICKS);
                clientTicks = serverTicks;
                serverTicksArrived = true;
            }
        } else if (MOTION_TICKS.equals(key)) {
            serverTicks = entityData.get(MOTION_TICKS);
            serverTicksArrived = true;
        }
    }

    // Seats.

    public int seatCount() {
        return blocks == null ? 0 : blocks.seats().size();
    }

    /** The seat a passenger is in, or -1. */
    public int seatOf(Entity passenger) {
        CompoundTag seats = entityData.get(SEATS);
        for (String key : seats.getAllKeys()) {
            if (seats.getUUID(key).equals(passenger.getUUID())) {
                return Integer.parseInt(key);
            }
        }
        return -1;
    }

    private boolean free(int seat) {
        return seat >= 0 && seat < seatCount() && !entityData.get(SEATS).contains(Integer.toString(seat));
    }

    private int firstFreeSeat() {
        for (int seat = 0; seat < seatCount(); seat++) {
            if (free(seat)) {
                return seat;
            }
        }
        return -1;
    }

    /** Seats {@code rider} in {@code seat}; false if that seat is taken or does not exist. */
    public boolean board(Entity rider, int seat) {
        if (rider.getVehicle() == this && seatOf(rider) == seat) {
            return true;
        }
        if (!free(seat)) {
            return false;
        }
        rider.stopRiding();
        pendingSeat = seat;
        // Forced, so that the rider's cooldown after leaving a seat does not apply.
        boolean riding = rider.startRiding(this, true);
        pendingSeat = -1;
        return riding;
    }

    private void setSeat(int seat, UUID rider) {
        CompoundTag seats = entityData.get(SEATS).copy();
        if (rider == null) {
            seats.remove(Integer.toString(seat));
        } else {
            seats.putUUID(Integer.toString(seat), rider);
        }
        entityData.set(SEATS, seats);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return firstFreeSeat() >= 0;
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (!level().isClientSide) {
            int seat = free(pendingSeat) ? pendingSeat : firstFreeSeat();
            if (seat >= 0) {
                setSeat(seat, passenger.getUUID());
                positionRider(passenger);
            }
        }
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide) {
            int seat = seatOf(passenger);
            if (seat >= 0) {
                setSeat(seat, null);
            }
        }
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        int seat = seatOf(passenger);
        if (blocks == null || seat < 0 || seat >= seatCount()) {
            return;
        }
        Vector3d eye = pose().toWorld(blocks.seatEye(seat));
        move.accept(passenger, eye.x, eye.y - passenger.getEyeHeight(), eye.z);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        // Above the whole craft, over the seat. A craft has no collision and testers can fly.
        int seat = seatOf(passenger);
        double x = seat >= 0 ? passenger.getX() : getX();
        double z = seat >= 0 ? passenger.getZ() : getZ();
        return new Vec3(x, getBoundingBoxForCulling().maxY + 1, z);
    }

    // Bounds. The physics box stays small; only drawing uses the craft's true extent.

    @Override
    public AABB getBoundingBoxForCulling() {
        if (blocks == null) {
            return getBoundingBox();
        }
        CraftPose pose = pose();
        AABB box = null;
        for (int corner = 0; corner < 8; corner++) {
            Vector3d p = pose.toWorld(
                    (corner & 1) == 0 ? 0 : blocks.sizeX(),
                    (corner & 2) == 0 ? 0 : blocks.sizeY(),
                    (corner & 4) == 0 ? 0 : blocks.sizeZ());
            AABB point = new AABB(p.x, p.y, p.z, p.x, p.y, p.z);
            box = box == null ? point : box.minmax(point);
        }
        return box;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double range = Math.max(1, getBoundingBoxForCulling().getSize()) * 64 * getViewScale();
        return distance < range * range;
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        // So that a client that has just received the craft does not start from an old count.
        entityData.set(MOTION_TICKS, motionTicks);
    }

    // Spawn data and saving.

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(number);
        buffer.writeDouble(rotation.x);
        buffer.writeDouble(rotation.y);
        buffer.writeDouble(rotation.z);
        buffer.writeDouble(rotation.w);
        blocks.write(buffer);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        number = buffer.readVarInt();
        rotation.set(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        previousRotation.set(rotation);
        rotationTarget.set(rotation);
        blocks = CraftBlocks.read(buffer);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Number", number);
        tag.putIntArray("Palette", blocks.paletteIds());
        tag.putIntArray("Blocks", blocks.packedBlocks());
        tag.put("Motion", motion.reanchor(motionTicks, motion.velocity(), motion.axis(), motion.rate()).toTag());
        tag.putBoolean("Described", described());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        number = tag.getInt("Number");
        blocks = CraftBlocks.fromIds(tag.getIntArray("Palette"), tag.getIntArray("Blocks"));
        setMotion(CraftMotion.fromTag(tag.getCompound("Motion")));
        previousRotation.set(rotation);
        entityData.set(DESCRIBED, tag.getBoolean("Described"));
    }

    /** All passengers that hold a seat, in seat order. */
    public List<Entity> seated() {
        return getPassengers().stream()
                .filter(p -> seatOf(p) >= 0)
                .sorted((a, b) -> Integer.compare(seatOf(a), seatOf(b)))
                .toList();
    }
}
