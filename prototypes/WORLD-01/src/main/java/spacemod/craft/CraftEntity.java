package spacemod.craft;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import org.joml.Quaternionf;
import org.slf4j.Logger;
import spacemod.clock.WorldClock;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.CraftMotion;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.time.UniverseClock;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/**
 * One spawned spacecraft. The entity's position is the craft's centre. The server computes the pose
 * from a {@link CraftMotion}; clients blend towards the position packets and the synced rotation.
 *
 * <p>A craft may be orbiting (FLY-01). That does not move it in Minecraft: its centre stands for a
 * point on the orbit, which is evaluated at the world clock's time.
 *
 * <p>What is saved about a craft is in its {@link CraftRecord}, not in this entity, which is only
 * its representation: it is not written into chunks (PERSIST-01). Debug motion and
 * pilot controls are not saved at all.
 */
public final class CraftEntity extends Entity implements IEntityWithComplexSpawn {
    private static final EntityDataAccessor<Quaternionf> ROTATION =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.QUATERNION);
    /** Seat number to the UUID of the player in it. */
    private static final EntityDataAccessor<CompoundTag> SEATS =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.COMPOUND_TAG);
    /** The committed orbit anchor and flight readings; empty when not orbiting. */
    private static final EntityDataAccessor<CompoundTag> ORBIT =
            SynchedEntityData.defineId(CraftEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final Logger LOG = LogUtils.getLogger();
    private static final int LERP_STEPS = 3;
    private static final String FUEL_KEY = "CraftFuel";
    private static final String INFINITE_FUEL_KEY = "CraftInfiniteFuel";
    private static final long INPUT_TIMEOUT_MICROS = 500_000;
    private static final long TICK_MICROS = UniverseClock.NORMAL_TICK_MICROS;
    private static final double TICK_SECONDS = TICK_MICROS / 1e6;
    private static final Vec NOSE = new Vec(0, 0, 1);
    /**
     * WORLD-01: on the surface a craft's entity stays known to its riders although the chunk under it is not
     * ready. Off only to measure what happens without it.
     */
    public static final boolean KEEP_KNOWN = Boolean.parseBoolean(System.getProperty("world01.keepKnown", "true"));

    /**
     * The ID, orbit, fuel and who is aboard. Until the entity joins a world it is its own; then,
     * if {@link #managed}, it is the universe's. A client uses only the ID and the orbit, which it
     * rebuilds from {@link #ORBIT}.
     */
    private CraftRecord record = new CraftRecord(UUID.randomUUID());
    private boolean managed;
    /** Read from a chunk by an earlier build; written there until the universe file holds it. */
    private boolean needsDiskCopy;
    private boolean removing;
    private boolean orbitFailureLogged;

    // Both sides: the rotation at the previous and current tick.
    private Quat rotation = Quat.IDENTITY;
    private Quat previousRotation = Quat.IDENTITY;

    // Server.
    /** World time seen before the previous normal orbital craft tick finished. */
    private long lastFlightTick = -1;
    private ServerPlayer pilot;
    private long lastInput;
    private double throttle;
    private boolean engineEnabled;
    private Vec steering = Vec.ZERO;
    private boolean thrusting;
    private Vec appliedSteering = Vec.ZERO;
    private AstroState publishedAnchor;
    private FlightTelemetry publishedFlight;
    private CraftMotion motion = CraftMotion.still(new CraftPose(Vec.ZERO, Quat.IDENTITY));
    private long motionTicks;
    private int pendingSeat = -1;
    /** The seat each former rider had, for choosing where they get up. */
    private final Map<UUID, Integer> leftSeats = new HashMap<>();

    // Client: blending towards what was last received.
    private Vec3 lerpTarget = Vec3.ZERO;
    private int lerpSteps;
    private Quat rotationTarget = Quat.IDENTITY;
    private int rotationSteps;

    public CraftEntity(EntityType<? extends CraftEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** A new craft at {@code pose}, not yet added to the level. */
    public static CraftEntity create(Level level, CraftPose pose) {
        CraftEntity craft = new CraftEntity(CraftEntities.CRAFT.get(), level);
        craft.setPos(pose.position().x(), pose.position().y(), pose.position().z());
        craft.setMotion(CraftMotion.still(pose));
        craft.previousRotation = craft.rotation;
        return craft;
    }

    /** The representation of {@code record}, not yet added to the level. */
    static CraftEntity of(Level level, CraftRecord record) {
        CraftEntity craft = new CraftEntity(CraftEntities.CRAFT.get(), level);
        craft.record = record;
        craft.managed = true;
        record.setEntity(craft);
        Vec position = record.position();
        craft.setPos(position.x(), position.y(), position.z());
        craft.setMotion(CraftMotion.still(new CraftPose(position, record.rotation())));
        craft.previousRotation = craft.rotation;
        craft.publishOrbit();
        return craft;
    }

    /** Makes this new entity the representation of its own data, which becomes a record. */
    CraftRecord adopt(boolean loadedFromDisk, long now) {
        managed = true;
        boundOrbitTime(now);
        needsDiskCopy = loadedFromDisk;
        record.setEntity(this);
        // /summon moves an entity after reading its data.
        setMotion(CraftMotion.still(new CraftPose(new Vec(getX(), getY(), getZ()), rotation)));
        return record;
    }

    /**
     * Keeps a time that the universe file would refuse out of the record (PERSIST-01 R10): earlier
     * builds and /summon can give any {@code long}.
     */
    private void boundOrbitTime(long now) {
        CoastingOrbit orbit = record.orbit();
        if (orbit == null) {
            return;
        }
        AstroState anchor = orbit.anchor();
        if (anchor.t() < 0) {
            LOG.warn("Craft {} has a negative orbit time, {}; dropping the orbit", craftId(), anchor.t());
            setOrbit(null);
        } else if (anchor.t() > now + TICK_MICROS) {
            LOG.warn("Craft {} has an orbit time, {}, later than the clock; using {}", craftId(), anchor.t(), now);
            setOrbit(new CoastingOrbit(new AstroState(anchor.body(), now, anchor.state()), Bodies.CATALOG, true));
        }
    }

    boolean needsDiskCopy() {
        return needsDiskCopy;
    }

    void savedInUniverse() {
        needsDiskCopy = false;
    }

    public UUID craftId() {
        return record.id();
    }

    public String shortId() {
        return craftId().toString().substring(0, 8);
    }

    public CraftPose pose() {
        return new CraftPose(new Vec(getX(), getY(), getZ()), rotation);
    }

    /** The pose between the previous and the current tick, for drawing and cameras. */
    public CraftPose pose(float partialTick) {
        Vec3 p = getPosition(partialTick);
        return new CraftPose(new Vec(p.x, p.y, p.z), previousRotation.slerp(rotation, partialTick));
    }

    // Orbit. Changed on the server; readable on both sides.

    public Optional<CoastingOrbit> orbit() {
        return Optional.ofNullable(record.orbit());
    }

    /**
     * Puts the craft on the orbit through {@code state}, replacing any it has, and stops its debug
     * velocity. Accepts any state: the debug commands validate theirs first. Server only.
     */
    public void placeInOrbit(AstroState state) {
        setOrbit(new CoastingOrbit(state, Bodies.CATALOG));
        setVelocity(Vec.ZERO);
    }

    /** @return false if the craft was not orbiting. Server only. */
    public boolean clearOrbit() {
        if (record.orbit() == null) {
            return false;
        }
        setOrbit(null);
        return true;
    }

    // Published at once, not from tick(): an empty craft does not tick while the game is frozen.
    private void setOrbit(CoastingOrbit newOrbit) {
        record.setOrbit(newOrbit);
        orbitFailureLogged = false;
        lastFlightTick = -1;
        resetControls();
        publishOrbit();
    }

    /** What clients are given of the orbit and flight readings. */
    public CompoundTag orbitTag() {
        return entityData.get(ORBIT).copy();
    }

    public Optional<FlightTelemetry> flightTelemetry() {
        return FlightTelemetry.fromOrbitTag(entityData.get(ORBIT));
    }

    private void publishOrbit() {
        CoastingOrbit orbit = record.orbit();
        AstroState anchor = orbit == null ? null : orbit.anchor();
        FlightTelemetry readings = orbit == null ? null
                : new FlightTelemetry(record.fuelKg(), record.infiniteFuel(), throttle, engineEnabled,
                        thrusting, appliedSteering);
        if (anchor != publishedAnchor || !Objects.equals(readings, publishedFlight)) {
            CompoundTag tag = OrbitTag.encode(orbit);
            if (readings != null) {
                readings.writeTo(tag);
            }
            entityData.set(ORBIT, tag);
            publishedAnchor = anchor;
            publishedFlight = readings;
        }
    }

    /** The craft's astronomical state at {@code t}, if it is orbiting and core can compute one. */
    public Optional<AstroState> astroState(long t) {
        return record.orbit() != null && record.orbit().stateAt(t) instanceof CoastingOrbit.At at
                ? Optional.of(at.state()) : Optional.empty();
    }

    /** The craft's flight region at {@code t} (FLY-01 R3), if it has an astronomical state then. */
    public Optional<RegionFrame> flightRegion(long t) {
        return astroState(t).map(state -> new RegionFrame(new Vector3(getX(), getY(), getZ()), state));
    }

    private void checkOrbit(long now) {
        if (!orbitFailureLogged && record.orbit().stateAt(now) instanceof CoastingOrbit.Failed failed) {
            orbitFailureLogged = true;
            LOG.warn("Craft {} has no astronomical state: {}, {}", craftId(), failed.reason(), failed.message());
        }
    }

    // Tank. Server only.

    /** Sets the tank, which the caller keeps within its capacity. An empty tank stops the engine. */
    void setFuelKg(double kg) {
        record.setFuelKg(kg);
        if (record.fuelKg() == 0) {
            engineEnabled = false;
            thrusting = false;
        }
        publishOrbit();
    }

    /** Switching on fills an empty tank; otherwise the amount is kept either way. */
    void setInfiniteFuel(boolean on) {
        record.switchInfiniteFuel(on);
        publishOrbit();
    }

    // Flight controls. Server only.

    private boolean isFlightCraft() {
        return isAlive() && level().dimension() == SpaceDimension.KEY && record.orbit() != null;
    }

    private boolean canPilot(ServerPlayer player) {
        return isFlightCraft() && player.level() == level() && player.isAlive() && !player.isSpectator()
                && !player.hasDisconnected() && player.getVehicle() == this && seatOf(player) == 0;
    }

    boolean acceptPilotInput(ServerPlayer player, PilotInput input) {
        if (!canPilot(player)) {
            return false;
        }
        long now = WorldClock.of(player.server).micros();
        if (pilot != player) {
            resetControls();
            pilot = player;
        } else {
            expireInput(now);
        }
        lastInput = now;
        steering = input.localAngularVelocity();
        throttle = Math.clamp(throttle + input.throttleStep() * 0.25, 0, 1);
        if (input.toggleEngine()) {
            engineEnabled = !engineEnabled && record.fuelKg() > 0;
        }
        if (!engineEnabled || throttle == 0) {
            thrusting = false;
        }
        publishOrbit();
        return true;
    }

    private void expireInput(long now) {
        if (now < lastInput || now - lastInput >= INPUT_TIMEOUT_MICROS) {
            engineEnabled = false;
            thrusting = false;
            steering = Vec.ZERO;
            appliedSteering = Vec.ZERO;
        }
    }

    private void resetControls() {
        pilot = null;
        engineEnabled = false;
        thrusting = false;
        steering = Vec.ZERO;
        appliedSteering = Vec.ZERO;
        throttle = 0;
    }

    private void tickFlight(long now) {
        long start = lastFlightTick;
        lastFlightTick = now;
        thrusting = false;
        appliedSteering = Vec.ZERO;
        boolean continuous = start >= 0 && now - start == TICK_MICROS;
        if ((pilot != null && !canPilot(pilot)) || (start >= 0 && !continuous)) {
            resetControls();
        }
        if (!continuous) {
            return;
        }
        expireInput(now);
        appliedSteering = steering;
        boolean turning = !steering.equals(Vec.ZERO);
        if (engineEnabled && throttle > 0) {
            burn(start, now, turning ? steering : motion.localAngularVelocity());
        }
        if (turning) {
            double rate = steering.length();
            Quat turn = Quat.about(steering.scale(1 / rate), rate * TICK_SECONDS);
            setMotion(CraftMotion.still(new CraftPose(pose().position(), rotation.mul(turn).normalized())));
        }
    }

    private void burn(long start, long end, Vec angularVelocity) {
        CoastingOrbit orbit = record.orbit();
        CoastingOrbit.Result startingOrbit = orbit.stateAt(start);
        if (startingOrbit instanceof CoastingOrbit.Failed failed) {
            stopFailedBurn(failed.reason() + ": " + failed.message());
            return;
        }
        CoastingOrbit.At coasted = (CoastingOrbit.At) startingOrbit;
        AstroState initial = coasted.state();
        FlightResult result;
        try {
            // Under infinite fuel the tank is the basis, so mass is constant, but never less than a
            // tick can consume: CORE-06 would cut the burn inside the interval.
            double propellant = record.infiniteFuel()
                    ? Math.max(record.fuelKg(), PoweredStep.TICK_PROPELLANT_KG) : record.fuelKg();
            result = PoweredStep.advance(initial, end, propellant, throttle,
                    astroVector(rotation.apply(NOSE)), astroVector(rotation.apply(angularVelocity)));
        } catch (IllegalArgumentException refused) {
            // A loaded anchor can be finite and still be unusable by CORE-06 (e.g. zero radius).
            stopFailedBurn(refused.getMessage());
            return;
        }
        if (result instanceof FlightResult.Success success) {
            FlightState state = success.state();
            boolean accuracyLost = orbit.accuracyLost()
                    || !coasted.accuracyGuaranteed() || !success.accuracyGuaranteed();
            record.setOrbit(new CoastingOrbit(new AstroState(initial.body(), state.time(), state.state()),
                    Bodies.CATALOG, accuracyLost));
            orbitFailureLogged = false;
            if (!record.infiniteFuel()) {
                record.setFuelKg(state.propellant());
                if (record.fuelKg() == 0) {
                    engineEnabled = false;
                }
            }
            // CORE-06 uses a half-open burn; at the endpoint it has already ended.
            thrusting = engineEnabled;
        } else if (result instanceof FlightResult.Failure failed) {
            stopFailedBurn(failed.reason() + ": " + failed.message());
        }
    }

    private void stopFailedBurn(String diagnostic) {
        engineEnabled = false;
        LOG.warn("Craft {} stopped its engine: {}", craftId(), diagnostic);
    }

    private static Vector3 astroVector(Vec nativeVector) {
        return NativeAxes.toAstro(new Vector3(nativeVector.x(), nativeVector.y(), nativeVector.z()));
    }

    // Motion. Server only.

    public CraftMotion motion() {
        return motion;
    }

    private void setMotion(CraftMotion newMotion) {
        motion = newMotion;
        motionTicks = 0;
        rotation = newMotion.start().rotation();
        record.setPose(newMotion.start().position(), rotation);
        entityData.set(ROTATION, toJoml(rotation));
    }

    public void setVelocity(Vec velocity) {
        setMotion(motion.withVelocity(motionTicks, velocity));
    }

    public void setSpin(CraftMotion.Axis axis, double degreesPerSecond) {
        setMotion(motion.withSpin(motionTicks, axis, degreesPerSecond));
    }

    public void stopMoving() {
        setMotion(motion.stopped(motionTicks));
    }

    private static Quaternionf toJoml(Quat q) {
        return new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w());
    }

    @Override
    public void tick() {
        // No super.tick(): a craft needs no fluid, portal, fire or void handling.
        firstTick = false;
        previousRotation = rotation;
        if (level().isClientSide) {
            clientTick();
            return;
        }
        // Not an unmanaged craft, one that an earlier build let out of space: it is left as it was,
        // and its saved time has not been checked.
        if (managed && record.orbit() != null && level() instanceof ServerLevel serverLevel) {
            long now = WorldClock.of(serverLevel.getServer()).micros();
            boolean flightCraft = isFlightCraft();
            if (flightCraft && (!serverLevel.getServer().tickRateManager().runsNormally() || now == lastFlightTick)) {
                return;
            }
            if (flightCraft) {
                tickFlight(now);
            }
            checkOrbit(now);
            publishOrbit();
        }
        // WORLD-01: Flight has moved it already, before the levels tick.
        if (flown()) {
            return;
        }
        motionTicks++;
        CraftPose pose = motion.poseAt(motionTicks);
        setPos(pose.position().x(), pose.position().y(), pose.position().z());
        rotation = pose.rotation();
        record.setPose(pose.position(), rotation);
        entityData.set(ROTATION, toJoml(rotation));
    }

    /** WORLD-01: puts the craft and its riders where the record's side says they are. Server only. */
    public void placeAt(Vec position, Quat newRotation) {
        setPos(position.x(), position.y(), position.z());
        CraftPose pose = new CraftPose(position, newRotation);
        if (!pose.equals(motion.start()) || motionTicks != 0) {
            setMotion(CraftMotion.still(pose));
        }
        getPassengers().forEach(this::positionRider);
    }

    /** WORLD-01: whether world01.server.Flight moves it. */
    public boolean flown() {
        return managed && record.place().flown();
    }

    /** WORLD-01: a crossing has begun: riders who leave this entity stay aboard the craft. */
    void handOver() {
        removing = true;
    }

    /**
     * WORLD-01: Minecraft hides an entity from every client while its chunk does not run entities, which is
     * most of the time for a fast craft over new terrain. Players are exempt from that; so are craft here.
     */
    @Override
    public boolean isAlwaysTicking() {
        return KEEP_KNOWN && (managed || level().isClientSide) && level().dimension() != SpaceDimension.KEY;
    }

    /**
     * WORLD-01: a craft that is flown is not kept in a chunk: with two players aboard Minecraft would, and take
     * them all out of the world when that chunk unloads behind a fast craft.
     */
    @Override
    public boolean shouldBeSaved() {
        return !flown() && super.shouldBeSaved();
    }

    private void clientTick() {
        if (lerpSteps > 0) {
            Vec3 next = position().add(lerpTarget.subtract(position()).scale(1.0 / lerpSteps));
            setPos(next.x, next.y, next.z);
            lerpSteps--;
        }
        if (rotationSteps > 0) {
            rotation = rotation.slerp(rotationTarget, 1.0 / rotationSteps);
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
        if (ROTATION.equals(key) && level().isClientSide) {
            Quaternionf q = entityData.get(ROTATION);
            rotationTarget = new Quat(q.x, q.y, q.z, q.w).normalized();
            rotationSteps = LERP_STEPS;
        }
        if (ORBIT.equals(key) && level().isClientSide) {
            record.setOrbit(OrbitTag.decode(entityData.get(ORBIT)));
        }
    }

    // Seats.

    /** The player in a seat, or null. */
    public UUID occupant(int seat) {
        CompoundTag seats = entityData.get(SEATS);
        String key = Integer.toString(seat);
        return seats.contains(key) ? seats.getUUID(key) : null;
    }

    /** The seat {@code entity} is in, or -1. */
    public int seatOf(Entity entity) {
        for (int seat = 0; seat < CraftDesign.SEATS.size(); seat++) {
            if (entity.getUUID().equals(occupant(seat))) {
                return seat;
            }
        }
        return -1;
    }

    private void setSeat(int seat, UUID rider) {
        CompoundTag seats = entityData.get(SEATS).copy();
        if (rider == null) {
            seats.remove(Integer.toString(seat));
        } else {
            seats.putUUID(Integer.toString(seat), rider);
        }
        entityData.set(SEATS, seats);
        if (seat == 0) {
            resetControls();
            publishOrbit();
        }
    }

    /**
     * Seats {@code player} in {@code seat}, from any distance. This and {@link #request} are the only
     * ways into a seat. Server only.
     *
     * @return null on success, otherwise why not; a refusal changes nothing
     */
    public String board(ServerPlayer player, int seat) {
        return board(player, seat, false);
    }

    /** WORLD-01: as above; {@code sameLook} for a player who already looks relative to the craft. */
    String board(ServerPlayer player, int seat, boolean sameLook) {
        if (isRemoved()) {
            return "that craft no longer exists";
        }
        if (seat < 0 || seat >= CraftDesign.SEATS.size()) {
            return "there is no seat " + seat;
        }
        if (player.level() != level()) {
            return player.getScoreboardName() + " is not in the craft's dimension";
        }
        if (player.isRemoved() || !player.isAlive()) {
            return player.getScoreboardName() + " is not alive";
        }
        if (occupant(seat) != null) {
            return "seat " + seat + " is occupied";
        }
        if (player.getVehicle() == this) {
            int old = seatOf(player);
            if (old >= 0) {
                setSeat(old, null);
            }
            setSeat(seat, player.getUUID());
            comeAboard(player, seat);
            positionRider(player);
            return null;
        }
        if (player.isPassenger()) {
            player.stopRiding();
            if (player.isPassenger()) {
                return player.getScoreboardName() + " cannot leave what they are riding";
            }
        }
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        // A seated player's look is relative to the craft: start them facing the nose.
        if (!sameLook) {
            player.setYRot(0);
            player.setXRot(0);
            player.setYHeadRot(0);
        }
        pendingSeat = seat;
        // Forced, so that the cooldown after getting up does not block sitting down again.
        boolean riding = player.startRiding(this, true);
        pendingSeat = -1;
        if (!riding) {
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.setYHeadRot(yaw);
            return player.getScoreboardName() + " could not be seated";
        }
        return null;
    }

    /** As {@link #board}, for a player asking for a seat themselves. */
    public String request(ServerPlayer player, int seat) {
        if (player.isSpectator()) {
            return "spectators cannot sit";
        }
        if (player.level() != level() || seat < 0 || seat >= CraftDesign.SEATS.size()) {
            return board(player, seat);
        }
        Vec3 eyes = player.getEyePosition();
        Vec eye = pose().toLocal(new Vec(eyes.x, eyes.y, eyes.z));
        Vec low = CraftDesign.SEATS.get(seat);
        AABB box = new AABB(low.x(), low.y(), low.z(), low.x() + 1, low.y() + 1, low.z() + 1);
        if (!(box.distanceToSqr(new Vec3(eye.x(), eye.y(), eye.z())) <= MAX_REQUEST_DISTANCE * MAX_REQUEST_DISTANCE)) {
            return "seat " + seat + " is too far away";
        }
        return board(player, seat);
    }

    private static final double MAX_REQUEST_DISTANCE = 6;

    /** Whether {@link #board} is in the middle of seating someone; other mounts are refused. */
    boolean isBoarding() {
        return pendingSeat >= 0;
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (!level().isClientSide && pendingSeat >= 0) {
            leftSeats.remove(passenger.getUUID());
            setSeat(pendingSeat, passenger.getUUID());
            comeAboard((ServerPlayer) passenger, pendingSeat);
        }
    }

    /** A player is aboard at most one craft. */
    private void comeAboard(ServerPlayer player, int seat) {
        Universe.of(player.server).release(player.getUUID());
        if (managed) {
            record.aboard().put(player.getUUID(), seat);
        }
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide) {
            int seat = seatOf(passenger);
            if (seat >= 0) {
                setSeat(seat, null);
                leftSeats.put(passenger.getUUID(), seat);
            }
            // A connected player getting up from a craft that stays is no longer aboard. One
            // logging out, or losing the entity under them, still is.
            if (!removing && !isRemoved() && passenger instanceof ServerPlayer player
                    && !CraftEvents.isLeaving(player)) {
                record.aboard().remove(player.getUUID());
            }
        }
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return passenger instanceof Player;
    }

    /**
     * Never: vanilla treats a vehicle with exactly one player in it as that player's own, saving it
     * into their player data instead of its chunk and removing it from the world when they log out.
     */
    @Override
    public boolean hasExactlyOnePlayerPassenger() {
        return false;
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        int seat = seatOf(passenger);
        if (seat < 0) {
            return;
        }
        Vec eye = pose().toWorld(CraftDesign.eye(seat));
        move.accept(passenger, eye.x(), eye.y() - passenger.getEyeHeight(), eye.z());
        if (!level().isClientSide) {
            // So that a player saved while seated does not drift on coming back.
            passenger.setDeltaMovement(Vec3.ZERO);
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Integer seat = leftSeats.remove(passenger.getUUID());
        if (seat == null) {
            return passenger.position();
        }
        // Their look was relative to the craft; keep them looking the same way in the world.
        Vec look = rotation.apply(Vec.look(passenger.getYRot(), passenger.getXRot()));
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x(), look.z()));
        passenger.setYRot(yaw);
        passenger.setYHeadRot(yaw);
        passenger.setXRot((float) Math.toDegrees(Math.atan2(-look.y(), Math.hypot(look.x(), look.z()))));
        passenger.setDeltaMovement(Vec3.ZERO);
        Vec body = pose().toWorld(CraftDesign.standing(seat));
        return new Vec3(body.x(), body.y() - 0.9, body.z());
    }

    /**
     * Unseats everyone and removes the entity from the world. The craft itself is destroyed only by
     * {@code /kill}, which comes here, and by the remove command, which destroys the record first.
     * Server only.
     */
    @Override
    public void remove(Entity.RemovalReason reason) {
        List<Entity> riders = List.copyOf(getPassengers());
        if (level() instanceof ServerLevel serverLevel && reason.shouldDestroy()) {
            if (managed && reason == Entity.RemovalReason.KILLED) {
                Universe.of(serverLevel.getServer()).destroy(craftId());
            }
            removing = true;
            // Before the craft counts as removed, so riders get the ordinary way out.
            riders.forEach(Entity::stopRiding);
            // The entity tracker, which normally tells a player where they got up, is going away.
            for (Entity rider : riders) {
                if (rider instanceof ServerPlayer player && player.connection != null) {
                    player.connection.teleport(
                            player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
                }
            }
        }
        super.remove(reason);
    }

    // A craft does not change dimension. Refused here, before Minecraft takes the riders out.

    @Override
    public boolean teleportTo(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relative,
            float yRot, float xRot) {
        if (managed && level != level()) {
            return false;
        }
        return super.teleportTo(level, x, y, z, relative, yRot, xRot);
    }

    @Override
    public Entity changeDimension(DimensionTransition transition) {
        if (managed && transition.newLevel() != level()) {
            return null;
        }
        return super.changeDimension(transition);
    }

    // Bounds. The entity's own box stays small; drawing uses the craft's true extent.

    @Override
    public AABB getBoundingBoxForCulling() {
        // Frames are drawn between the previous and current poses, so culling must cover both.
        CraftPose previous = new CraftPose(new Vec(xo, yo, zo), previousRotation);
        return hullBox(pose()).minmax(hullBox(previous));
    }

    private static AABB hullBox(CraftPose pose) {
        AABB box = null;
        for (int corner = 0; corner < 8; corner++) {
            Vec p = pose.toWorld(new Vec(
                    (corner & 1) == 0 ? 0 : CraftDesign.WIDTH,
                    (corner & 2) == 0 ? 0 : CraftDesign.HEIGHT,
                    (corner & 4) == 0 ? 0 : CraftDesign.LENGTH));
            AABB point = new AABB(p.x(), p.y(), p.z(), p.x(), p.y(), p.z());
            box = box == null ? point : box.minmax(point);
        }
        return box;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
    }

    // Spawn data and saving.

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ROTATION, new Quaternionf());
        builder.define(SEATS, new CompoundTag());
        builder.define(ORBIT, new CompoundTag());
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(craftId());
        buffer.writeDouble(rotation.x());
        buffer.writeDouble(rotation.y());
        buffer.writeDouble(rotation.z());
        buffer.writeDouble(rotation.w());
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        record = new CraftRecord(buffer.readUUID());
        rotation = new Quat(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble())
                .normalized();
        previousRotation = rotation;
        rotationTarget = rotation;
        rotationSteps = 0;
    }

    @Override
    public boolean saveAsPassenger(CompoundTag tag) {
        return (!managed || needsDiskCopy) && super.saveAsPassenger(tag);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putUUID("CraftId", craftId());
        ListTag q = new ListTag();
        for (double value : new double[] {rotation.x(), rotation.y(), rotation.z(), rotation.w()}) {
            q.add(DoubleTag.valueOf(value));
        }
        tag.put("CraftRotation", q);
        tag.putDouble(FUEL_KEY, record.fuelKg());
        tag.putBoolean(INFINITE_FUEL_KEY, record.infiniteFuel());
        if (record.orbit() != null) {
            tag.put("CraftOrbit", OrbitTag.encode(record.orbit()));
        }
    }

    // How craft were saved before PERSIST-01, and how /summon describes a new one.
    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (managed) {
            return; // /data merge: the record is what counts.
        }
        if (tag.hasUUID("CraftId")) {
            record = new CraftRecord(tag.getUUID("CraftId"));
        }
        ListTag q = tag.getList("CraftRotation", Tag.TAG_DOUBLE);
        Quat saved = q.size() == 4
                ? new Quat(q.getDouble(0), q.getDouble(1), q.getDouble(2), q.getDouble(3)).normalized()
                : Quat.IDENTITY;
        setMotion(CraftMotion.still(new CraftPose(new Vec(getX(), getY(), getZ()), saved)));
        previousRotation = rotation;
        record.setFuelKg(readFuel(tag));
        record.setInfiniteFuel(tag.getBoolean(INFINITE_FUEL_KEY));
        setOrbit(OrbitTag.decode(tag.getCompound("CraftOrbit")));
    }

    private double readFuel(CompoundTag tag) {
        if (!tag.contains(FUEL_KEY)) {
            return PoweredStep.TANK_KG;
        }
        double saved = tag.getDouble(FUEL_KEY);
        if (tag.contains(FUEL_KEY, Tag.TAG_ANY_NUMERIC) && saved >= 0 && saved <= PoweredStep.TANK_KG) {
            return saved;
        }
        LOG.warn("Craft {} has an unreadable fuel quantity: {}; treating tank as empty", craftId(), tag.get(FUEL_KEY));
        return 0;
    }
}
