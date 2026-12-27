package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.newProfile;
import static spacemod.gametest.TestSupport.server;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariants;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.OrbitTag;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.Cells;
import spacemod.region.Coordinates;
import spacemod.region.Destination;
import spacemod.region.Halt;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.region.ShiftMessage;
import spacemod.region.Transfer;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Location;
import spacemod.universe.Place;
import spacemod.universe.StructureRecord;
import spacemod.universe.Universe;

/** Game tests for REGION-04; requirement numbers refer to its task spec. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegionGameTests {
    private static final double MU = 3.98600435507e14;
    private static final double EARTH = 6_371_008.8;
    private static final Logger LOG = LogUtils.getLogger();
    /** All tests share a server. Each keeps to its own altitude, where nobody else comes near. */
    private static final int LOWEST = 1000;

    /** A test's players and craft in orbit, away from everyone else's. */
    static final class Orbiters {
        final Scene s;
        final GameTestHelper helper;
        final ServerLevel level;
        final RegionManager regions;
        final Universe universe;
        private final double altitude;
        private final List<UUID> craft = new ArrayList<>();
        private final List<Entity> things = new ArrayList<>();
        private final List<Runnable> watches = new ArrayList<>();
        private final List<String> wrong = new ArrayList<>();
        /** Why the test has failed, or null. */
        private String failed;

        Orbiters(GameTestHelper helper, int number) {
            this.s = new Scene(helper, 600 + number);
            this.helper = helper;
            this.level = s.level;
            this.regions = RegionManager.of(server(helper));
            this.universe = Universe.of(server(helper));
            this.altitude = (LOWEST + 50 * number) * 1000.0;
            Scene.widenView(server(helper));
            watch(this::craftAreInPlace);
        }

        long now() {
            return universe.micros();
        }

        /** Moving with the scene's circular orbit, but for these offsets in Minecraft's axes. */
        AstroState state(Vector3 offset, Vector3 velocity) {
            double r = EARTH + altitude;
            double w = Math.sqrt(MU / (r * r * r));
            double a = w * now() / 1e6;
            Vector3 position = new Vector3(r * Math.cos(a), r * Math.sin(a), 0);
            Vector3 along = new Vector3(-r * w * Math.sin(a), r * w * Math.cos(a), 0);
            return new AstroState(BodyCatalog.EARTH, now(), new StateVector(
                    position.plus(new Vector3(offset.x(), -offset.z(), offset.y())),
                    along.plus(new Vector3(velocity.x(), -velocity.z(), velocity.y()))));
        }

        UUID craft(Vector3 offset, Vector3 velocity) {
            CraftRecord record = new CraftRecord(UUID.randomUUID());
            record.setLocation(new Location.Orbiting(
                    new CoastingOrbit(state(offset, velocity), Bodies.CATALOG)));
            universe.register(record);
            craft.add(record.id());
            return record.id();
        }

        CraftRecord record(UUID id) {
            return universe.craft(id).orElseThrow();
        }

        /** The craft's state now, with this much more velocity, in Minecraft's axes and m/s. */
        void push(UUID id, double x, double y, double z) {
            AstroState state = ((CoastingOrbit.At) record(id).orbit().stateAt(now())).state();
            record(id).setLocation(new Location.Orbiting(new CoastingOrbit(new AstroState(state.body(), state.t(),
                    new StateVector(state.state().position(), state.state().velocity().plus(new Vector3(x, -z, y)))),
                    Bodies.CATALOG)));
        }

        /** Between the hulls' bounding spheres. */
        double gap(UUID one, UUID other) {
            return ((CoastingOrbit.At) record(one).orbit().stateAt(now())).state().state().position()
                    .minus(((CoastingOrbit.At) record(other).orbit().stateAt(now())).state().state().position()).norm()
                    - 2 * CraftPresenceRadius.VALUE;
        }

        /** Now, about the body, in m/s. */
        Vector3 velocity(CoastingOrbit orbit) {
            return ((CoastingOrbit.At) orbit.stateAt(now())).state().state().velocity();
        }

        CraftEntity entity(UUID id) {
            CraftEntity entity = CraftPresence.loaded(record(id));
            check(helper, entity != null, "craft " + id + " has no entity");
            return entity;
        }

        /** A player with a client, in creative. */
        ServerPlayer player() {
            return player(newProfile());
        }

        ServerPlayer player(GameProfile profile) {
            ServerPlayer joined = s.join(profile);
            joined.setGameMode(GameType.CREATIVE);
            TestClient.of(joined);
            return joined;
        }

        /** As /spacemod craft seat does for a craft that is not in the world. */
        ServerPlayer pilot(UUID id) {
            ServerPlayer joined = player();
            joined.teleportTo(level, s.x, 64, s.z, 0, 0);
            s.ok(s.operator(), "seat " + joined.getScoreboardName() + " " + id + " 0");
            return joined;
        }

        boolean seated(ServerPlayer player, UUID id) {
            return player.getVehicle() instanceof CraftEntity craft && craft.craftId().equals(id);
        }

        <T extends Entity> T add(EntityType<T> type, Vec3 at) {
            T entity = type.create(level);
            entity.moveTo(at.x, at.y, at.z, 0, 0);
            check(helper, level.addFreshEntity(entity), "could not add " + type);
            things.add(entity);
            return entity;
        }

        /** An entity that has its place already. */
        <T extends Entity> T hang(T entity) {
            check(helper, level.addFreshEntity(entity), "could not add " + entity);
            things.add(entity);
            return entity;
        }

        ItemEntity item(Vec3 at, int count) {
            ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.IRON_INGOT, count), 0, 0, 0);
            check(helper, level.addFreshEntity(item), "could not add an item");
            things.add(item);
            return item;
        }

        /** Entities in the world with this UUID. */
        long copies(UUID id) {
            long found = 0;
            for (Entity entity : level.getAllEntities()) {
                found += entity.getUUID().equals(id) ? 1 : 0;
            }
            return found;
        }

        long left(UUID id) {
            return universe.left().stream().flatMap(group -> group.things().stream())
                    .filter(thing -> thing.entity().getUUID("UUID").equals(id)).count();
        }

        /** How often the universe file has it, written at this moment. */
        long saved(UUID id) {
            check(helper, universe.flush(server(helper)), "could not write the universe file");
            try {
                return NbtIo.readCompressed(server(helper).getWorldPath(LevelResource.ROOT).resolve("data")
                        .resolve(Universe.NAME + ".dat"), NbtAccounter.unlimitedHeap()).getCompound("data")
                        .getList("Left", Tag.TAG_COMPOUND).stream()
                        .flatMap(group -> ((CompoundTag) group).getList("Things", Tag.TAG_COMPOUND).stream())
                        .filter(thing -> ((CompoundTag) thing).getCompound("Entity").getUUID("UUID").equals(id)).count();
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        /** What a Minecraft place and velocity (blocks per tick) in a region stand for. */
        AstroState state(Region region, Vec3 at, Vec3 perTick) {
            return region.frame(now()).toAstro(new NativeState(Coordinates.vector(at),
                    Coordinates.vector(perTick).scale(20)));
        }

        /** Adds a check that runs at the end of every tick. The first failure is reported by {@link #fine}. */
        void watch(Runnable watch) {
            Runnable safe = () -> {
                try {
                    watch.run();
                } catch (Throwable failure) {
                    if (wrong.size() < 3) {
                        wrong.add("tick " + server(helper).getTickCount() + ": " + failure.getMessage());
                    }
                }
            };
            watches.add(safe);
            TestClient.watch(safe);
        }

        void fine() {
            check(helper, wrong.isEmpty(), String.join("; ", wrong));
        }

        /** R3, worked out here from the records alone. */
        private void craftAreInPlace() {
            for (UUID id : craft) {
                CraftRecord record = universe.craft(id).orElse(null);
                CraftEntity entity = record == null ? null : CraftPresence.loaded(record);
                Region region = record == null ? null : regions.regionOf(record);
                if (entity == null || region == null || regions.isWaiting(record)) {
                    continue;
                }
                Vector3 r = ((CoastingOrbit.At) record.orbit().stateAt(now())).state().state().position();
                Vector3 o = ((CoastingOrbit.At) region.origin().stateAt(now())).state().state().position();
                Vector3 d = r.minus(o);
                Vector3 a = region.anchor();
                double off = entity.position().distanceTo(new Vec3(a.x() + d.x(), a.y() + d.z(), a.z() - d.y()));
                check(helper, off < 1e-3, "a craft is " + off + " m from where its state puts it");
            }
        }

        /** With what the server has just sent. */
        Vec3 clientVelocity(ServerPlayer player) {
            TestClient.of(player).read();
            return TestClient.of(player).velocity;
        }

        /** Follows something in a region and checks that no transfer changes its state (R4). */
        void keepsItsState(String name, java.util.function.Supplier<Region> region,
                java.util.function.Supplier<Vec3> at, java.util.function.Supplier<Vec3> perTick) {
            AstroState[] last = new AstroState[1];
            watch(() -> {
                Region in = region.get();
                if (in == null) {
                    last[0] = null;
                    return;
                }
                AstroState state = state(in, at.get(), perTick.get());
                AstroState before = last[0];
                last[0] = state;
                if (before != null) {
                    StateVector coasted = ((CoastingOrbit.At) new CoastingOrbit(before, Bodies.CATALOG)
                            .stateAt(now())).state().state();
                    double moved = state.state().position().minus(coasted.position()).norm();
                    double faster = state.state().velocity().minus(coasted.velocity()).norm();
                    check(helper, moved < 0.01 && faster < 0.01,
                            name + " jumped by " + moved + " m and " + faster + " m/s");
                }
            });
        }

        /** A step of the test. The first that fails ends it: a sequence would go on with the next. */
        Runnable step(Runnable body) {
            return () -> {
                if (failed != null) {
                    helper.fail(failed); // Found while waiting, which a sequence takes for "not yet".
                }
                try {
                    fine();
                    body.run();
                } catch (Throwable failure) {
                    failed = failure instanceof GameTestAssertException ? failure.getMessage() : failure.toString()
                            + " at " + failure.getStackTrace()[0];
                    close();
                    helper.fail(failed);
                }
            };
        }

        /** Something to wait for, unless the test has failed or fails meanwhile, which the next step reports. */
        Runnable until(Runnable condition) {
            return () -> {
                if (failed == null && !wrong.isEmpty()) {
                    step(() -> { }).run();
                }
                if (failed == null) {
                    condition.run();
                }
            };
        }

        /**
         * As {@link #until}, at nearly the pace of a real server: these ticks follow each other at
         * once, and chunks, which load in real time, would come after craft have passed each other. While
         * a transfer waits for them, at that pace exactly.
         */
        Runnable slowlyUntil(Runnable condition) {
            return until(() -> {
                TestClient.runChunkTasks(level, regions.isWaitingForChunks() ? 50 : 10, () -> false);
                condition.run();
            });
        }

        void close() {
            watches.forEach(TestClient::unwatch);
            // As the remove command does it: the record, then what stands for it in the world.
            craft.forEach(id -> universe.craft(id).ifPresent(record -> {
                CraftEntity entity = CraftPresence.loaded(record);
                regions.destroy(record);
                if (entity != null) {
                    entity.discard();
                }
            }));
            things.forEach(thing -> {
                universe.left().forEach(group -> group.things()
                        .removeIf(left -> left.entity().getUUID("UUID").equals(thing.getUUID())));
                Entity loaded = level.getEntity(thing.getUUID());
                if (loaded != null) {
                    loaded.discard();
                }
            });
            s.close();
        }
    }

    // R2, R3, R4: two craft meet, share a region, and part again.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void craftMeetAndPart(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 1);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(30, 0, -190), Vector3.ZERO);
        ServerPlayer[] pilots = new ServerPlayer[3];
        Entity[] things = new Entity[3];
        AstroState[] anchors = new AstroState[2];
        int[] ids = new int[1];
        long[] merged = new long[1];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    pilots[0] = o.pilot(a);
                    pilots[1] = o.pilot(b);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilots[0], a) && o.seated(pilots[1], b), "not seated")))
                .thenExecute(o.step(() -> {
                    Region first = o.regions.regionOf(o.record(a));
                    Region second = o.regions.regionOf(o.record(b));
                    check(helper, first != second, "they share a region from the start");
                    check(helper, !first.cell().equals(second.cell()), "two regions in one cell");
                    // A floating player beside A, and an item and a ridden cow beside B.
                    pilots[2] = o.player();
                    Vec3 by = o.entity(a).position().add(12, 0, 0);
                    pilots[2].teleportTo(o.level, by.x, by.y, by.z, 0, 0);
                    Vec3 near = o.entity(b).position();
                    things[0] = o.item(near.add(8, 1, 0), 7);
                    things[0].setDeltaMovement(0.01, 0.02, -0.005);
                    things[1] = o.add(EntityType.COW, near.add(-8, 0, 0));
                    things[2] = o.add(EntityType.CHICKEN, near.add(-8, 1, 0));
                    check(helper, things[2].startRiding(things[1], true), "the chicken would not ride");
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(pilots[2]) == o.regions.regionOf(o.record(a)),
                            "the player beside A is not in its region");
                    for (ServerPlayer pilot : pilots) {
                        TestClient.of(pilot).read();
                        TestClient.of(pilot).forgetRemoved();
                    }
                    check(helper, TestClient.of(pilots[1]).visible.contains(things[0].getId())
                            && TestClient.of(pilots[1]).visible.contains(things[2].getId()), "B does not see its things");
                    ids[0] = o.entity(b).getId();
                    // Only now, as chunks load in real time and these ticks do not wait for it: B and
                    // its things close at 8 m/s, to pass 30 m to the side.
                    StateVector craft = ((CoastingOrbit.At) o.record(b).orbit().stateAt(o.now())).state().state();
                    o.record(b).setLocation(new Location.Orbiting(new CoastingOrbit(new AstroState(BodyCatalog.EARTH,
                            o.now(), new StateVector(craft.position(), craft.velocity().plus(new Vector3(0, -8, 0)))),
                            Bodies.CATALOG)));
                    things[0].setDeltaMovement(things[0].getDeltaMovement().add(0, 0, 0.4));
                    things[1].setDeltaMovement(things[1].getDeltaMovement().add(0, 0, 0.4));
                    anchors[0] = o.record(a).orbit().anchor();
                    anchors[1] = o.record(b).orbit().anchor();
                    for (Entity thing : List.of(things[0], things[1])) {
                        o.keepsItsState(thing.getType().toShortString(),
                                () -> o.regions.regions().stream().filter(region -> region.cell()
                                        .contains(thing.getX(), thing.getZ())).findFirst().orElse(null),
                                thing::position, thing::getDeltaMovement);
                    }
                    o.keepsItsState("the floating player", () -> o.regions.regionOf(pilots[2]),
                            pilots[2]::position, () -> o.clientVelocity(pilots[2]));
                    // A client that has a rider and not the craft hears of no movement: the rider hangs still.
                    int[] seen = {pilots[1].getId(), pilots[0].getId()};
                    o.watch(() -> {
                        for (int i = 0; i < 2; i++) {
                            TestClient client = TestClient.of(pilots[i]);
                            client.read();
                            check(helper, client.visible.contains(seen[i])
                                    == client.visible.contains(o.entity(i == 0 ? b : a).getId()),
                                    "a client sees one of a craft and its rider, "
                                    + o.entity(a).distanceTo(o.entity(b)) + " m away");
                        }
                    });
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(a)) == o.regions.regionOf(o.record(b)),
                        "not one region yet")))
                .thenExecute(o.step(() -> {
                    merged[0] = server(helper).getTickCount();
                    double gap = o.entity(a).position().distanceTo(o.entity(b).position())
                            - 2 * CraftPresenceRadius.VALUE;
                    check(helper, gap <= 112 && gap > 105, "they came to share a region at a gap of " + gap);
                    for (int i = 0; i < 2; i++) {
                        check(helper, o.record(i == 0 ? a : b).orbit().anchor() == anchors[i], "an orbit was changed");
                    }
                    // A's side had more players, so B came to it with all it had about it.
                    check(helper, o.regions.regionOf(o.record(a)).cell()
                            .contains(things[0].getX(), things[0].getZ()), "the item stayed behind");
                    check(helper, things[2].getVehicle() == things[1], "the chicken fell off");
                    check(helper, o.entity(b).getId() == ids[0], "B has another entity");
                    check(helper, o.regions.playersOf(o.regions.regionOf(o.record(a))).size() == 3, "someone is missing");
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    for (ServerPlayer pilot : pilots) {
                        TestClient client = TestClient.of(pilot);
                        client.read();
                        check(helper, client.removed.isEmpty(), "a client was told to forget " + client.how + "; merged in tick " + merged[0]);
                    }
                    check(helper, o.seated(pilots[0], a) && o.seated(pilots[1], b), "someone lost their seat");
                }))
                // They share a region from farther than Minecraft shows entities at this view distance.
                .thenWaitUntil(o.until(() -> check(helper, o.gap(a, b) < 50, "still far apart")))
                .thenIdle(2)
                .thenExecute(o.step(() -> {
                    check(helper, TestClient.of(pilots[0]).visible.contains(o.entity(b).getId()), "A does not see B, "
                            + o.entity(b).getId() + " at " + o.entity(b).position() + ", from " + pilots[0].position()
                            + " at view distance " + server(helper).getPlayerList().getViewDistance() + ", but "
                            + TestClient.of(pilots[0]).visible + ", forgot " + TestClient.of(pilots[0]).removed);
                    check(helper, TestClient.of(pilots[1]).visible.contains(o.entity(a).getId()), "B does not see A");
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(a)) != o.regions.regionOf(o.record(b)),
                        "still one region")))
                .thenExecute(o.step(() -> {
                    double apart = ((CoastingOrbit.At) o.record(a).orbit().stateAt(o.now())).state().state().position()
                            .minus(((CoastingOrbit.At) o.record(b).orbit().stateAt(o.now())).state().state()
                                    .position()).norm() - 2 * CraftPresenceRadius.VALUE;
                    check(helper, apart > 240 && apart < 245, "they parted at a gap of " + apart);
                    check(helper, o.regions.regionOf(o.record(b)) != null && o.seated(pilots[1], b)
                            && o.seated(pilots[0], a), "a pilot has no region or seat");
                    check(helper, o.regions.regionOf(pilots[2]) == o.regions.regionOf(o.record(a)), "the wrong side");
                    check(helper, TestClient.of(pilots[1]).removed.stream()
                            .noneMatch(id -> id == o.entity(b).getId() || id == things[0].getId()
                                    || id == things[1].getId() || id == things[2].getId()),
                            "B's pilot was told to forget what stayed beside them");
                    check(helper, o.copies(things[0].getUUID()) == 1 && things[2].getVehicle() == things[1],
                            "the things are not there once");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    /** As VEH-02's box has it, written out so that the test does not use the rule's own constant. */
    private static final class CraftPresenceRadius {
        static final double VALUE = Math.sqrt(3.5 * 3.5 + 2.5 * 2.5 + 6.5 * 6.5);
    }

    // R4 to R7: everything that makes a transfer awkward, together, through every kind of one.
    @GameTest(template = "empty", batch = "regionTogether", timeoutTicks = 12000)
    public static void awkwardCompanyKeepsItsStateThroughEveryTransfer(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 10);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(30, 0, -190), Vector3.ZERO);
        UUID empty = o.craft(new Vector3(30, 0, -220), Vector3.ZERO);
        ServerPlayer[] pilots = new ServerPlayer[2];
        ServerPlayer[] who = new ServerPlayer[5];
        Entity[] things = new Entity[5];
        int[] recentred = new int[1];
        Vec3 along = new Vec3(0, 0, 0.4); // As B will go: 8 m/s.
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    pilots[0] = o.pilot(a);
                    pilots[1] = o.pilot(b);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilots[0], a) && o.seated(pilots[1], b)
                        && o.regions.regionOf(o.record(empty)) == o.regions.regionOf(o.record(b)), "not all there")))
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(o.record(a)) != o.regions.regionOf(o.record(b)), "one region already");
                    Vec3 near = o.entity(b).position();
                    for (int i = 0; i < 5; i++) {
                        who[i] = o.player();
                        Vec3 at = near.add(new Vec3[] {new Vec3(12, 0, 0), new Vec3(-10, 2, 0), new Vec3(-10, 2, 0),
                                new Vec3(-10, 8, 0), new Vec3(0, 14, 0)}[i]);
                        who[i].teleportTo(o.level, at.x, at.y, at.z, 0, 0);
                        TestClient.of(who[i]).connected = true;
                    }
                    things[0] = o.add(EntityType.BOAT, near.add(-10, 0, 0));
                    things[1] = o.add(EntityType.BOAT, near.add(-10, 6, 0));
                    things[2] = o.add(EntityType.COW, near.add(15, 0, 0));
                    things[3] = o.item(near.add(10, 8, 0), 5);
                    things[4] = o.add(EntityType.ENDER_PEARL, near.add(10, -6, 0));
                }))
                .thenIdle(10)
                .thenExecute(o.step(() -> {
                    check(helper, who[1].startRiding(things[0], true) && who[2].startRiding(things[0], true)
                            && who[3].startRiding(things[1], true), "someone is in no boat");
                    ((Cow) things[2]).setLeashedTo(who[0], true);
                    ((ThrownEnderpearl) things[4]).setOwner(who[0]);
                    who[4].kill();
                    check(helper, who[4].isDeadOrDying(), "still alive");
                }))
                .thenIdle(40) // The dead leave the world, but not the game, after 20 ticks.
                .thenExecute(o.step(() -> {
                    check(helper, who[4].isRemoved(), "the dead player is still in the world");
                    for (ServerPlayer player : who) {
                        check(helper, o.regions.regionOf(player) == o.regions.regionOf(o.record(b)), "in another region");
                        TestClient.of(player).refused = 0;
                    }
                    o.push(b, 0, 0, 8);
                    o.push(empty, 0, 0, 8);
                    for (Entity thing : things) {
                        thing.setDeltaMovement(along);
                    }
                    things[3].setDeltaMovement(along.add(0.01, 0.005, 0)); // Thrown.
                    TestClient.of(who[0]).velocity = along;
                    for (Entity thing : things) {
                        o.keepsItsState(thing.getType().toShortString() + " " + thing.getId(), () -> o.regions.regions()
                                .stream().filter(region -> region.cell().contains(thing.getX(), thing.getZ()))
                                .findFirst().orElse(null), thing::position, () -> thing.getControllingPassenger()
                                instanceof ServerPlayer driver ? o.clientVelocity(driver) : thing.getDeltaMovement());
                    }
                    o.keepsItsState("the floating player", () -> o.regions.regionOf(who[0]), who[0]::position,
                            () -> o.clientVelocity(who[0]));
                    AstroState[] origin = new AstroState[1];
                    o.watch(() -> {
                        AstroState now = o.regions.regionOf(o.record(b)).origin().anchor();
                        recentred[0] += now == origin[0] ? 0 : 1;
                        origin[0] = now;
                    });
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(a))
                        == o.regions.regionOf(o.record(b)), "not one region yet")))
                .thenExecute(o.step(() -> recentred[0] = 0))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, recentred[0] > 0, "not recentred yet")))
                .thenExecute(o.step(() -> {
                    // Everything is measured from the first block of a structure from here on.
                    Vec3 at = o.entity(a).position().add(-30, 0, 0);
                    TestClient.act(() -> o.level.setBlockAndUpdate(BlockPos.containing(at),
                            Blocks.STONE.defaultBlockState()));
                }))
                .thenIdle(2)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(o.record(b)).structure() != null, "no structure");
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(a))
                        != o.regions.regionOf(o.record(b)), "still one region")))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(o.record(b));
                    check(helper, o.regions.regionOf(o.record(empty)) == region, "the empty craft is elsewhere");
                    check(helper, who[4].isRemoved() && o.regions.regionOf(who[4]) == o.regions.regionOf(o.record(a)),
                            "the dead player is not where they died");
                    for (ServerPlayer player : List.of(who).subList(0, 4)) {
                        check(helper, o.regions.regionOf(player) == region, player.getScoreboardName() + " is elsewhere");
                        check(helper, TestClient.of(player).refused == 0, "the server refused where a transfer put "
                                + player.getScoreboardName() + ", " + TestClient.of(player).refused + " times");
                    }
                    for (Entity thing : things) {
                        check(helper, o.copies(thing.getUUID()) == 1 && region.cell().contains(thing.getX(), thing.getZ()),
                                thing + " is not with them once");
                    }
                    check(helper, things[0].getPassengers().equals(List.of(who[1], who[2]))
                            && things[1].getPassengers().equals(List.of(who[3])), "someone fell out of a boat");
                    check(helper, ((Cow) things[2]).getLeashHolder() == who[0], "the lead broke");
                    check(helper, ((ThrownEnderpearl) things[4]).getOwner() == who[0], "nobody's pearl");
                    Region built = o.regions.regionOf(o.record(a));
                    o.level.removeBlock(Coordinates.block(built.structure().anchor()), false);
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R4, R6: Minecraft keeps a shulker that rides nothing on the block grid and gives it no velocity, so a
    // transfer, or being left, may move it, and it always has the velocity of its region's origin (CR-1, CR-2).
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aShulkerMovesAtMostHalfABlockInATransfer(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 13);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] players = new ServerPlayer[2];
        Shulker[] shulker = new Shulker[1];
        AstroState[] last = new AstroState[1];
        CoastingOrbit[] origin = new CoastingOrbit[1];
        int[] transfers = new int[1];
        boolean[] leaving = new boolean[1];
        Vec3[] place = new Vec3[1];
        startSequenceWithRecentrings(helper.startSequence()
                .thenExecute(o.step(() -> players[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(players[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 near = o.entity(a).position();
                    players[1] = o.player();
                    players[1].teleportTo(o.level, near.x + 12, near.y, near.z, 0, 0);
                    shulker[0] = o.add(EntityType.SHULKER, near.add(0.3, 12.2, 0.4));
                    shulker[0].setNoAi(true);
                }))
                .thenIdle(10)
                .thenExecute(o.step(() -> o.watch(() -> {
                    if (leaving[0]) {
                        return;
                    }
                    Region region = o.regions.regionOf(o.record(a));
                    AstroState state = o.state(region, shulker[0].position(), shulker[0].getDeltaMovement());
                    if (origin[0] != null && origin[0] != region.origin()) {
                        StateVector was = ((CoastingOrbit.At) new CoastingOrbit(last[0], Bodies.CATALOG)
                                .stateAt(o.now())).state().state();
                        Vector3 moved = state.state().position().minus(was.position());
                        LOG.info("A transfer moved a shulker by {} m and changed its velocity by {} m/s",
                                moved, state.state().velocity().minus(was.velocity()).norm());
                        check(helper, Math.max(Math.abs(moved.x()), Math.max(Math.abs(moved.y()),
                                Math.abs(moved.z()))) <= 0.5 + 1e-3, "a transfer moved a shulker by " + moved + " m");
                        Vector3 change = o.velocity(region.origin()).minus(o.velocity(origin[0]));
                        check(helper, state.state().velocity().minus(was.velocity()).minus(change).norm() < 0.01,
                                "a shulker's velocity did not change as its region's origin's did");
                        transfers[0]++;
                    }
                    origin[0] = region.origin();
                    last[0] = state;
                }))), o, a, players, transfers)
                .thenExecute(o.step(() -> {
                    // Into the cabin, whose place it keeps while it is left.
                    leaving[0] = true;
                    Vec3 centre = o.entity(a).position();
                    shulker[0].setPos(centre.x + 1, centre.y, centre.z + 1);
                    place[0] = shulker[0].position().subtract(centre);
                    o.s.leave(players[1]);
                    o.s.leave(players[0]);
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    UUID id = shulker[0].getUUID();
                    check(helper, o.copies(id) == 0 && o.left(id) == 1, "the shulker is not left once");
                    players[0] = o.pilot(a);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(players[0], a), "not seated")))
                .thenIdle(30)
                .thenExecute(o.step(() -> {
                    UUID id = shulker[0].getUUID();
                    check(helper, o.copies(id) == 1 && o.left(id) == 0, "the shulker is not back once");
                    Entity back = o.level.getEntity(id);
                    Vec3 off = back.position().subtract(o.entity(a).position()).subtract(place[0]);
                    check(helper, Math.max(Math.abs(off.x), Math.max(Math.abs(off.y), Math.abs(off.z))) <= 0.5 + 1e-3,
                            "a shulker that was left is " + off + " m from its place");
                    Region region = o.regions.regionOf(o.record(a));
                    check(helper, o.state(region, back.position(), back.getDeltaMovement()).state().velocity()
                            .minus(o.velocity(region.origin())).norm() < 0.01, "a shulker moves in its region");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    /**
     * Follows where something is, as opposed to how it moves: what its place stands for, coasting with the
     * region, may not change in a transfer by more than {@code allowed} along an axis, nor its velocity, if
     * it has one of its own, by more than R4 allows.
     */
    private static final class Kept {
        private final Orbiters o;
        private final String name;
        private final UUID id;
        private final boolean velocity;
        /** m along each axis */
        double allowed = 0.01;
        int transfers;
        private CoastingOrbit origin;
        private AstroState place;
        private AstroState moving;

        Kept(Orbiters o, String name, Entity entity, boolean velocity) {
            this.o = o;
            this.name = name;
            this.id = entity.getUUID();
            this.velocity = velocity;
            o.watch(this::look);
        }

        private void look() {
            Entity entity = o.level.getEntity(id);
            Region region = entity == null ? null : o.regions.regions().stream()
                    .filter(r -> r.cell().contains(entity.getX(), entity.getZ())).findFirst().orElse(null);
            if (region == null) {
                origin = null;
                return;
            }
            AstroState here = o.state(region, entity.position(), Vec3.ZERO);
            AstroState going = o.state(region, entity.position(), entity.getDeltaMovement());
            boolean moved = origin != null && origin != region.origin();
            AstroState before = place;
            AstroState went = moving;
            origin = region.origin();
            place = here;
            moving = going;
            if (!moved) {
                return;
            }
            transfers++;
            Vector3 off = here.state().position().minus(coasted(before).position());
            check(o.helper, Math.max(Math.abs(off.x()), Math.max(Math.abs(off.y()), Math.abs(off.z()))) <= allowed,
                    name + " moved by " + off + " m in a transfer");
            if (velocity) {
                double faster = going.state().velocity().minus(coasted(went).velocity()).norm();
                check(o.helper, faster < 0.01, name + " changed its velocity by " + faster + " m/s");
            }
        }

        private StateVector coasted(AstroState state) {
            return ((CoastingOrbit.At) new CoastingOrbit(state, Bodies.CATALOG).stateAt(o.now())).state().state();
        }
    }

    private static void checkAnchoredByTheCentre(Orbiters o, UUID craft) {
        Region region = o.regions.regionOf(o.record(craft));
        double off = region.anchor().minus(region.cell().centre()).norm();
        check(o.helper, off <= 1, "recentred " + off + " blocks from the centre of the cell");
    }

    // R4, R6 (CR-3): what Minecraft keeps on the block grid stays in its place through a recentring and a
    // split, as the move is a whole number of blocks. Into a region that is there already it may move by up
    // to a block, and so may what was left.
    @GameTest(template = "empty", batch = "regionGrid", timeoutTicks = 8000)
    public static void whatTheBlockGridHoldsKeepsItsPlace(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 15);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] pilot = new ServerPlayer[1];
        ServerPlayer[] rider = new ServerPlayer[1];
        ServerPlayer[] far = new ServerPlayer[3];
        Entity[] things = new Entity[4];
        Kept[] kept = new Kept[4];
        Vec3[] near = new Vec3[1];
        Vec3[] inCabin = new Vec3[1];
        helper.startSequence()
                .thenExecute(o.step(() -> pilot[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilot[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    near[0] = o.entity(a).position();
                    rider[0] = o.player();
                    Vec3 at = near[0].add(16, -6, 0);
                    rider[0].teleportTo(o.level, at.x, at.y, at.z, 0, 0);
                    TestClient.of(rider[0]).connected = true;
                    for (int i = 0; i < 3; i++) {
                        far[i] = o.player();
                        far[i].teleportTo(o.level, near[0].x + 12, near[0].y + 3 * i, near[0].z, 0, 0);
                        TestClient.of(far[i]).connected = true;
                    }
                    things[2] = o.add(EntityType.SHULKER, near[0].add(12, -10, 0));
                    things[3] = o.add(EntityType.SHULKER, at);
                    ((Shulker) things[2]).setNoAi(true);
                    ((Shulker) things[3]).setNoAi(true);
                }))
                .thenIdle(10)
                .thenExecute(o.step(() -> {
                    check(helper, rider[0].startRiding(things[3], true), "the player would not ride the shulker");
                    Region region = o.regions.regionOf(o.record(a));
                    region.setRecentring(region.recentring().withTicks(1));
                    things[0] = hangFixedFrame(o, near[0].add(12, 6, 0));
                    // Gone after 100 ticks for want of a wall: the recentrings and the split come first.
                    things[1] = hangPainting(o, near[0].add(12, 12, 0));
                }))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    kept[0] = new Kept(o, "the item frame", things[0], true);
                    kept[1] = new Kept(o, "the painting", things[1], true);
                    kept[2] = new Kept(o, "the shulker", things[2], false);
                    kept[3] = new Kept(o, "the ridden shulker", things[3], false);
                    // The mean goes 81 blocks along x, and the velocity it is measured with changes.
                    o.push(a, 8, 0, 0);
                    for (int i = 0; i < 3; i++) {
                        far[i].teleportTo(o.level, near[0].x + 130, near[0].y + 3 * i, near[0].z, 0, 0);
                    }
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, kept[0].transfers >= 1, "not recentred yet")))
                .thenExecute(o.step(() -> {
                    checkAnchoredByTheCentre(o, a);
                    o.push(a, 8, 0, 0);
                    Vec3 by = o.entity(a).position();
                    for (int i = 0; i < 3; i++) {
                        far[i].teleportTo(o.level, by.x + 12, by.y + 3 * i, by.z + 150, 0, 0);
                    }
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, kept[0].transfers >= 2, "not recentred twice yet")))
                .thenExecute(o.step(() -> {
                    checkAnchoredByTheCentre(o, a);
                    // Three players stay, and the craft with its pilot, the rider and the things go.
                    Vec3 by = o.entity(a).position();
                    for (int i = 0; i < 3; i++) {
                        far[i].teleportTo(o.level, by.x + 12, by.y + 3 * i, by.z + 600, 0, 0);
                    }
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(a))
                        != o.regions.regionOf(far[0]), "not split yet")))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(o.record(a));
                    Vector3 beside = region.anchor().minus(region.cell().centre());
                    check(helper, Math.max(Math.abs(beside.x()), Math.max(Math.abs(beside.y()), Math.abs(beside.z())))
                            <= 0.5 + 1e-6, "a new region is anchored " + beside + " from its cell's centre");
                    for (int i = 0; i < 4; i++) {
                        check(helper, things[i].isAlive() && region.cell().contains(things[i].getX(), things[i].getZ()),
                                things[i] + " did not go with the craft");
                        check(helper, kept[i].transfers >= 3, "the watch of " + things[i] + " saw "
                                + kept[i].transfers + " transfers");
                    }
                    check(helper, rider[0].getVehicle() == things[3], "the rider fell off");
                    things[1].discard();
                    // To where the craft is, in their own region's measure, with the craft at rest in it.
                    Region theirs = o.regions.regionOf(far[0]);
                    StateVector craft = ((CoastingOrbit.At) o.record(a).orbit().stateAt(o.now())).state().state();
                    AstroState origin = ((CoastingOrbit.At) theirs.origin().stateAt(o.now())).state();
                    AstroState rest = new AstroState(origin.body(), origin.t(),
                            new StateVector(craft.position(), origin.state().velocity()));
                    o.record(a).setLocation(new Location.Orbiting(new CoastingOrbit(rest, Bodies.CATALOG)));
                    Vector3 there = theirs.frame(o.now()).toNative(rest).position();
                    for (int i = 0; i < 3; i++) {
                        far[i].teleportTo(o.level, there.x() + 12, there.y() + 3 * i, there.z(), 0, 0);
                    }
                    for (Kept one : kept) {
                        one.allowed = 1;
                    }
                    kept[2].allowed = 0.5 + 0.01;
                    kept[3].allowed = 0.5 + 0.01;
                    kept[0].transfers = 0;
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(a))
                        == o.regions.regionOf(far[0]), "not merged yet")))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    check(helper, kept[0].transfers >= 1, "the frame was not seen to be moved");
                    // Into the cabin, whose place it keeps while it is left.
                    Vec3 centre = o.entity(a).position();
                    Vec3 to = centre.add(1, 0, 1);
                    things[0].setPos(to.x, to.y, to.z);
                    inCabin[0] = things[0].position().subtract(centre);
                    kept[0].allowed = Double.MAX_VALUE; // Put there by hand.
                    for (ServerPlayer player : far) {
                        o.s.leave(player);
                    }
                    o.s.leave(rider[0]);
                    o.s.leave(pilot[0]);
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    UUID id = things[0].getUUID();
                    check(helper, o.copies(id) == 0 && o.left(id) == 1, "the frame is not left once");
                    pilot[0] = o.pilot(a);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilot[0], a)
                        && o.copies(things[0].getUUID()) == 1, "not back yet")))
                .thenExecute(o.step(() -> {
                    Entity back = o.level.getEntity(things[0].getUUID());
                    Vec3 off = back.position().subtract(o.entity(a).position()).subtract(inCabin[0]);
                    check(helper, Math.max(Math.abs(off.x), Math.max(Math.abs(off.y), Math.abs(off.z))) <= 1 + 1e-3,
                            "a frame that was left is " + off + " m from its place");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    private static Entity hangFixedFrame(Orbiters o, Vec3 at) {
        ItemFrame frame = new ItemFrame(o.level, BlockPos.containing(at), Direction.NORTH);
        CompoundTag tag = frame.saveWithoutId(new CompoundTag());
        tag.putBoolean("Fixed", true);
        frame.load(tag);
        return o.hang(frame);
    }

    /** Two blocks wide and high, so that its own position is on the edge of a block. */
    private static Entity hangPainting(Orbiters o, Vec3 at) {
        Painting painting = new Painting(o.level, BlockPos.containing(at), Direction.NORTH, o.level.registryAccess()
                .registryOrThrow(Registries.PAINTING_VARIANT).getHolderOrThrow(PaintingVariants.MATCH));
        return o.hang(painting);
    }

    // R8, R4: who a command takes along keeps their offset from the craft, on a shulker too.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aCommandTakesAShulkerRiderAtTheSameOffset(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 16);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] players = new ServerPlayer[2];
        Shulker[] shulker = new Shulker[1];
        Region[] before = new Region[1];
        Vec3[] offset = new Vec3[1];
        helper.startSequence()
                .thenExecute(o.step(() -> players[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(players[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 at = o.entity(a).position().add(16.3, -6, 0.4);
                    players[1] = o.player();
                    players[1].teleportTo(o.level, at.x, at.y, at.z, 0, 0);
                    TestClient.of(players[1]).connected = true;
                    shulker[0] = o.add(EntityType.SHULKER, at);
                    shulker[0].setNoAi(true);
                }))
                .thenIdle(10)
                .thenExecute(o.step(() -> check(helper, players[1].startRiding(shulker[0], true), "would not ride")))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    before[0] = o.regions.regionOf(o.record(a));
                    offset[0] = shulker[0].position().subtract(o.entity(a).position());
                    o.s.ok(o.s.operator(), "orbit " + a + " earth circular " + (LOWEST + 50 * 16 + 25));
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(o.record(a)) != null
                        && o.regions.regionOf(players[1]) == o.regions.regionOf(o.record(a))
                        && o.regions.regionOf(o.record(a)) != before[0], "not taken along yet")))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    Vec3 off = shulker[0].position().subtract(o.entity(a).position()).subtract(offset[0]);
                    check(helper, off.length() < 0.01, "a ridden shulker was taken along " + off + " m from its offset");
                    check(helper, players[1].getVehicle() == shulker[0], "the rider fell off");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R4: Minecraft stops a mob that moves at less than 0.06 m/s along an axis. A mob at rest in a region
    // moves so slowly after a small change of the origin's velocity, and must go on doing so.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aMobKeepsASmallVelocityAfterATransfer(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 14);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] players = new ServerPlayer[2];
        Cow[] cow = new Cow[1];
        CoastingOrbit[] origin = new CoastingOrbit[1];
        AstroState[] was = new AstroState[1];
        helper.startSequence()
                .thenExecute(o.step(() -> players[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(players[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 near = o.entity(a).position();
                    players[1] = o.player();
                    players[1].teleportTo(o.level, near.x + 12, near.y, near.z, 0, 0);
                    cow[0] = o.add(EntityType.COW, near.add(0.3, 12.2, 0.4));
                    cow[0].setNoAi(true);
                }))
                .thenIdle(50) // Longer than the recentring interval.
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(o.record(a));
                    origin[0] = region.origin();
                    was[0] = o.state(region, cow[0].position(), cow[0].getDeltaMovement());
                    // The origin becomes the mean of the craft's state and the player's: half of this.
                    o.push(a, 0.08, 0, 0);
                    Vec3 at = players[1].position();
                    players[1].teleportTo(o.level, at.x + 175, at.y, at.z, 0, 0);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper,
                        o.regions.regionOf(o.record(a)).origin() != origin[0], "not recentred yet")))
                .thenIdle(10)
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(o.record(a));
                    double change = o.velocity(region.origin()).minus(o.velocity(origin[0])).norm();
                    check(helper, change > 0.02 && change < 0.055,
                            "the origin's velocity changed by " + change + " m/s, which tests nothing");
                    StateVector wanted = ((CoastingOrbit.At) new CoastingOrbit(was[0], Bodies.CATALOG)
                            .stateAt(o.now())).state().state();
                    StateVector is = o.state(region, cow[0].position(), cow[0].getDeltaMovement()).state();
                    double faster = is.velocity().minus(wanted.velocity()).norm();
                    LOG.info("The origin's velocity changed by {} m/s and the cow's by {} m/s", change, faster);
                    check(helper, faster < 0.01, "a mob's velocity changed by " + faster + " m/s");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    /** Three recentrings, each with another velocity of the origin: the craft gains speed, a player moves away. */
    private static GameTestSequence startSequenceWithRecentrings(GameTestSequence sequence, Orbiters o, UUID craft,
            ServerPlayer[] players, int[] transfers) {
        for (int i = 1; i <= 3; i++) {
            int wanted = i;
            sequence = sequence.thenExecute(o.step(() -> {
                o.push(craft, 8, 0, 0);
                Vec3 at = players[1].position();
                players[1].teleportTo(o.level, at.x + 175, at.y, at.z, 0, 0);
            })).thenWaitUntil(o.slowlyUntil(() -> check(o.helper, transfers[0] >= wanted, "not recentred yet")));
        }
        return sequence;
    }

    // R4: a transfer changes what places are measured from. It is no news of how anything moves, so in
    // what a client is told, everything goes on as evenly as in any other tick.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void clientsAreToldOfEvenMotionThroughATransfer(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 42);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID b = o.craft(new Vector3(25, 0, 0), Vector3.ZERO);
        ServerPlayer[] players = new ServerPlayer[2];
        ItemEntity[] item = new ItemEntity[1];
        CoastingOrbit[] origin = new CoastingOrbit[1];
        int[] transfers = new int[1];
        Vec3 craftStep = new Vec3(0, 0, 0.15);
        Vec3 itemStep = new Vec3(0, 0.1, 0.2);
        GameTestSequence sequence = helper.startSequence()
                .thenExecute(o.step(() -> players[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(players[0], a)
                        && o.regions.regionOf(o.record(b)) != null, "not all there")))
                .thenExecute(o.step(() -> {
                    Vec3 near = o.entity(a).position();
                    players[1] = o.player();
                    players[1].teleportTo(o.level, near.x + 12, near.y, near.z, 0, 0);
                    item[0] = o.item(near.add(8, 0, 0), 3);
                    item[0].setDeltaMovement(itemStep);
                    o.push(b, 0, 0, 3);
                }))
                .thenIdle(25)
                .thenExecute(o.step(() -> {
                    TestClient client = TestClient.of(players[0]);
                    client.read();
                    Vec3[] was = {client.told(o.entity(b)).subtract(client.told(o.entity(a))), null};
                    int[] when = new int[1];
                    origin[0] = o.regions.regionOf(o.record(a)).origin();
                    o.watch(() -> {
                        client.read();
                        CoastingOrbit now = o.regions.regionOf(o.record(a)).origin();
                        transfers[0] += now == origin[0] ? 0 : 1;
                        origin[0] = now;
                        Vec3 from = client.told(o.entity(a));
                        Vec3 craft = client.told(o.entity(b)).subtract(from);
                        double off = craft.subtract(was[0]).distanceTo(craftStep);
                        was[0] = craft;
                        check(helper, off < 0.002, "a craft was told " + off + " m off its course");
                        if (client.toldThisTick(item[0])) {
                            int tick = server(helper).getTickCount();
                            Vec3 at = client.told(item[0]).subtract(from);
                            if (was[1] != null) {
                                double away = at.subtract(was[1]).distanceTo(itemStep.scale(tick - when[0]));
                                check(helper, away < 0.01, "an item was told " + away + " m off its course");
                            }
                            was[1] = at;
                            when[0] = tick;
                        }
                    });
                }));
        for (int i = 1; i <= 2; i++) {
            int wanted = i;
            // Far enough that the mean of the three is over 64 m from the anchor, and back.
            double by = i == 1 ? 230 : -230;
            sequence = sequence.thenExecute(o.step(() -> {
                Vec3 at = players[1].position();
                players[1].teleportTo(o.level, at.x + by, at.y, at.z, 0, 0);
            })).thenWaitUntil(o.slowlyUntil(() -> check(helper, transfers[0] >= wanted, "not recentred yet")))
                    .thenIdle(30);
        }
        sequence.thenExecute(o.step(() -> check(helper, item[0].isAlive(), "the item is gone")))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R4 and R7: a first block that appears after the world has moved in a tick, as one typed at the
    // console does, and as anything a test does does.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aStructureBegunWithinATickKeepsAThingsCourse(GameTestHelper helper) {
        aStructureBeginsBesideAThing(helper, 43, false);
    }

    // The same between two ticks, as a player's block comes.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aStructureBegunBetweenTicksKeepsAThingsCourse(GameTestHelper helper) {
        aStructureBeginsBesideAThing(helper, 44, true);
    }

    private static void aStructureBeginsBesideAThing(GameTestHelper helper, int number, boolean betweenTicks) {
        Orbiters o = new Orbiters(helper, number);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID c = o.craft(new Vector3(73, 0, 0), Vector3.ZERO);
        ServerPlayer[] pilot = new ServerPlayer[1];
        ItemEntity[] item = new ItemEntity[1];
        BlockPos[] first = new BlockPos[1];
        Region[] region = new Region[1];
        helper.startSequence()
                .thenExecute(o.step(() -> pilot[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilot[0], a)
                        && o.regions.regionOf(o.record(c)) != null, "not all there")))
                .thenExecute(o.step(() -> {
                    item[0] = o.item(o.entity(a).position().add(0, 10, 0), 1);
                    // The structure takes this craft's velocity, and the thing's is measured from it.
                    o.push(c, 0, 0, 1.6);
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    region[0] = o.regions.regionOf(o.record(a));
                    check(helper, region[0] == o.regions.regionOf(o.record(c)), "not one region");
                    o.keepsItsState("the item", () -> region[0], item[0]::position, item[0]::getDeltaMovement);
                }))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    // By the record: the craft has an entity only once its chunk has loaded.
                    Vec at = o.regions.position(o.record(c));
                    first[0] = BlockPos.containing(at.x(), at.y() + 15, at.z());
                    Runnable place = () -> o.level.setBlockAndUpdate(first[0], Blocks.STONE.defaultBlockState());
                    if (betweenTicks) {
                        server(helper).tell(new TickTask(server(helper).getTickCount(), place));
                    } else {
                        place.run();
                    }
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    check(helper, region[0].structure() != null, "no structure");
                    o.level.setBlockAndUpdate(first[0], Blocks.AIR.defaultBlockState());
                }))
                .thenWaitUntil(o.until(() -> check(helper, region[0].structure() == null, "not ended")))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R1: a region is there for connected players, and its cell is free afterwards.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aRegionEndsWithItsLastPlayer(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 2);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID empty = o.craft(new Vector3(0, 0, 40), Vector3.ZERO);
        ServerPlayer[] pilot = new ServerPlayer[1];
        Region[] region = new Region[1];
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(o.record(a)) == null, "a region without a player");
                    check(helper, o.regions.position(o.record(a)) == null, "a position without a region");
                    pilot[0] = o.pilot(a);
                }))
                .thenWaitUntil(o.until(() -> check(helper, o.seated(pilot[0], a)
                        && o.regions.regionOf(o.record(empty)) != null, "not seated, or the other has not joined")))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    region[0] = o.regions.regionOf(o.record(a));
                    check(helper, region[0] == o.regions.regionOf(o.record(empty)), "not one region");
                    o.entity(empty);
                    o.s.leave(pilot[0]);
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    check(helper, !o.regions.regions().contains(region[0]), "still there");
                    for (UUID id : List.of(a, empty)) {
                        check(helper, o.regions.regionOf(o.record(id)) == null
                                && CraftPresence.loaded(o.record(id)) == null, "a craft is still in the world");
                    }
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R4: the destination's dimension.
    @GameTest(template = "empty")
    public static void aTransferToAnotherDimensionIsRefused(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 3);
        AstroState state = o.state(Vector3.ZERO, Vector3.ZERO);
        Cow cow = EntityType.COW.create(o.level);
        cow.setPos(1, 70, 2);
        cow.setDeltaMovement(0.1, 0, 0);
        RegionFrame frame = new RegionFrame(new Vector3(100_000, 128, 0), state);
        List<Transfer.Mover> movers = List.of(new Transfer.Mover(cow, state, Vector3.ZERO));
        try {
            new Transfer(new Destination(server(helper).overworld(), frame), movers, Halt.Kind.MERGE);
            helper.fail("a transfer to the overworld was accepted");
        } catch (IllegalArgumentException refused) {
            check(helper, refused.getMessage().contains("minecraft:overworld"), refused.getMessage());
        }
        check(helper, cow.position().equals(new Vec3(1, 70, 2)) && cow.level() == o.level
                && cow.getDeltaMovement().equals(new Vec3(0.1, 0, 0)), "the refusal changed something");
        // And the place it names in its own dimension is where the state is.
        Transfer accepted = new Transfer(new Destination(o.level, frame), movers, Halt.Kind.MERGE);
        check(helper, accepted.arrivals().equals(List.of(new Vector3(100_000, 128, 0))), "arrives elsewhere");
        o.close();
        helper.succeed();
    }

    // R5, keeping pace through a transfer. Told of the new frame later than of the velocities in it, a
    // client brakes its player towards the old one; the chunks in between made that several ticks.
    @GameTest(template = "empty")
    public static void aClientIsToldTheNewFrameWithTheVelocitiesInIt(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 3);
        AstroState still = o.state(Vector3.ZERO, Vector3.ZERO);
        AstroState moving = o.state(new Vector3(5, 0, 0), new Vector3(0, 0, 4));
        Cow cow = EntityType.COW.create(o.level);
        cow.setPos(1, 70, 2);
        RegionFrame before = new RegionFrame(new Vector3(100_000, 128, 0), still);
        RegionFrame after = new RegionFrame(new Vector3(100_000, 128, 0), moving);
        Vector3 velocity = before.toNative(still).velocity();
        Transfer.Mover mover = new Transfer.Mover(cow, still, velocity);
        // Twice, as a boat with two players is found: the client must not move it twice.
        Transfer transfer = new Transfer(new Destination(o.level, after), List.of(mover, mover), Halt.Kind.RECENTRE);
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), o.level.registryAccess());
        ShiftMessage.CODEC.encode(wire, transfer.message(true, null));
        ShiftMessage told = ShiftMessage.CODEC.decode(wire);
        check(helper, !wire.isReadable(), "the message has more in it than is read");
        CoastingOrbit origin = OrbitTag.decode(told.region().orElseThrow().origin());
        check(helper, origin.stateAt(moving.t()) instanceof CoastingOrbit.At at && at.state().equals(moving)
                && told.region().get().anchor().equals(new Vec3(100_000, 128, 0)), "another frame than it moves into");
        check(helper, told.moved().size() == 1, "told to move it " + told.moved().size() + " times");
        Vec3 faster = told.moved().get(0).faster();
        check(helper, Math.abs(faster.length() - 4 * 0.05) < 1e-9, "faster by " + faster);
        check(helper, told.moved().get(0).told().equals(cow.position().add(told.moved().get(0).shift())),
                "what follows is relative to " + told.moved().get(0).told());
        check(helper, transfer.message(false, null).region().isEmpty(), "a frame where there is no region");
        o.close();
        helper.succeed();
    }

    // R8.
    // Its own batch, because it brings things near the entry point.
    @GameTest(template = "empty", batch = "regionEntry", timeoutTicks = 4000)
    public static void commandsTakeWhoeverIsBesideTheCraft(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 4);
        Scene s = o.s;
        ServerPlayer[] who = new ServerPlayer[3];
        UUID[] id = new UUID[1];
        long[] asked = new long[1];
        s.start()
                .thenExecute(o.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 30")))
                .thenIdle(2)
                .thenExecute(o.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    id[0] = craft.craftId();
                    who[0] = o.player();
                    who[0].teleportTo(o.level, s.x, 64, s.z, 0, 0);
                    check(helper, craft.board(who[0], 2) == null, "could not sit");
                    who[1] = o.player();
                    who[1].teleportTo(o.level, s.x + 100, 70, s.z, 0, 0);
                    who[2] = o.player();
                    who[2].teleportTo(o.level, s.x + 140, 64, s.z, 0, 0);
                    craft.setSpin(spacemod.craft.math.CraftMotion.Axis.YAW, 10);
                }))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    s.ok(s.operator(), "orbit " + id[0] + " earth circular " + (LOWEST + 200));
                    asked[0] = o.now();
                    check(helper, o.record(id[0]).orbit() != null && o.record(id[0]).position() == null,
                            "the record does not say so at once");
                }))
                .thenWaitUntil(o.until(() -> check(helper, o.regions.regionOf(who[1]) != null, "not in a region")))
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(o.record(id[0]));
                    CraftEntity craft = o.entity(id[0]);
                    check(helper, region != null && region == o.regions.regionOf(who[0])
                            && region == o.regions.regionOf(who[1]), "not together");
                    check(helper, craft.seatOf(who[0]) == 2 && craft.motion().degreesPerSecond() == 10,
                            "seat or spin changed");
                    check(helper, who[1].position().subtract(craft.position()).distanceTo(new Vec3(100, 6, 0)) < 0.01,
                            "taken to " + who[1].position().subtract(craft.position()));
                    check(helper, who[2].position().distanceTo(s.at(140, 0, 0)) < 0.01
                            && o.regions.regionOf(who[2]) == null, "someone 140 m away was taken along");
                    // Another craft made here has the state of the place, at rest.
                    Vec3 at = craft.position().add(0, 30, 0);
                    s.ok(s.operator(), "spawn " + at.x + " " + at.y + " " + at.z);
                }))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(o.record(id[0]));
                    UUID made = o.regions.craftOf(region).stream().filter(c -> !c.equals(id[0])).findFirst().orElseThrow();
                    o.craft.add(made);
                    StateVector mine = o.record(made).orbit().stateAt(o.now()) instanceof CoastingOrbit.At at
                            ? at.state().state() : null;
                    StateVector other = o.record(id[0]).orbit().stateAt(o.now()) instanceof CoastingOrbit.At at
                            ? at.state().state() : null;
                    check(helper, mine.velocity().minus(other.velocity()).norm() < 0.01
                            && Math.abs(mine.position().minus(other.position()).norm() - 30) < 0.01, "not at rest there");
                    s.ok(s.operator(), "orbit " + id[0] + " clear");
                    check(helper, o.record(id[0]).orbit() == null && o.record(id[0]).position().y() == 64,
                            "the record does not say so at once");
                }))
                .thenWaitUntil(o.until(() -> check(helper, o.regions.regionOf(who[0]) == null
                        && Cells.of(who[0].getX(), who[0].getZ()).equals(Cells.Cell.PARKING), "not back, but at "
                                + who[0].position() + ", waiting: " + o.regions.isWaiting(o.record(id[0]))
                                + ", to be at " + o.record(id[0]).position())))
                .thenExecute(o.step(() -> {
                    CraftEntity craft = o.entity(id[0]);
                    Vec at = o.record(id[0]).position();
                    check(helper, craft.position().distanceTo(new Vec3(at.x(), at.y(), at.z())) < 1e-3, "not parked");
                    check(helper, Math.hypot(at.x() - 0.5, at.z() - 0.5) >= 16 + CraftPresenceRadius.VALUE,
                            "too near the entry point: " + at);
                    for (CraftRecord other : o.universe.crafts()) {
                        check(helper, other.id().equals(id[0]) || other.position() == null || other.position().sub(at)
                                .length() >= 16 + 2 * CraftPresenceRadius.VALUE, "too near another craft");
                    }
                    check(helper, craft.seatOf(who[0]) == 2, "the rider lost their seat");
                    check(helper, who[1].position().subtract(craft.position()).distanceTo(new Vec3(100, 6, 0)) < 0.05,
                            "taken to " + who[1].position().subtract(craft.position()));
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R5: where players come back to.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void playersComeBackWhereTheirCompanyIs(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 5);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        GameProfile inside = newProfile();
        GameProfile outside = newProfile();
        ServerPlayer[] who = new ServerPlayer[3];
        AstroState[] coasting = new AstroState[1];
        Vec3[] offset = new Vec3[1];
        helper.startSequence()
                .thenExecute(o.step(() -> who[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 centre = o.entity(a).position();
                    who[1] = o.player(inside);
                    who[1].teleportTo(o.level, centre.x + 1, centre.y - 1.4, centre.z + 2, 0, 0);
                    who[2] = o.player(outside);
                    who[2].teleportTo(o.level, centre.x + 20, centre.y, centre.z, 0, 0);
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> TestClient.of(who[2]).velocity = new Vec3(0.05, 0, 0)))
                .thenIdle(10)
                .thenExecute(o.step(() -> {
                    offset[0] = who[1].position().subtract(o.entity(a).position());
                    o.s.leave(who[1]);
                    o.s.leave(who[2]);
                    check(helper, o.universe.players().get(inside.getId()) instanceof Place.With with
                            && with.object().equals(a), "inside the hull, but not saved with the craft");
                    Place place = o.universe.players().get(outside.getId());
                    check(helper, place instanceof Place.Coasting, "in the open, but saved as " + place);
                    coasting[0] = ((Place.Coasting) place).orbit().anchor();
                    // Meanwhile their craft goes to the other side of the Earth.
                    o.s.ok(o.s.operator(), "orbit " + a + " earth circular " + (LOWEST + 250) + " 70");
                }))
                .thenIdle(40)
                .thenExecute(o.step(() -> {
                    who[1] = o.player(inside);
                    who[2] = o.player(outside);
                }))
                .thenIdle(5)
                .thenWaitUntil(o.until(() -> check(helper, o.regions.regionOf(who[1]) != null
                        && o.regions.regionOf(who[2]) != null, "not back in regions")))
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(who[1]) == o.regions.regionOf(o.record(a)), "not with the craft");
                    check(helper, who[1].position().subtract(o.entity(a).position()).distanceTo(offset[0]) < 0.02,
                            "elsewhere in the craft");
                    check(helper, o.regions.regionOf(who[2]) != o.regions.regionOf(who[1]), "drawn along by the craft");
                    AstroState there = o.regions.floatingState(who[2]);
                    StateVector wanted = ((CoastingOrbit.At) new CoastingOrbit(coasting[0], Bodies.CATALOG)
                            .stateAt(o.now())).state().state();
                    check(helper, there.state().position().minus(wanted.position()).norm() < 0.2
                            && there.state().velocity().minus(wanted.velocity()).norm() < 0.02,
                            "not coasted on: " + there + " instead of " + wanted);
                    // Away again, and now the craft is destroyed.
                    o.s.leave(who[1]);
                    o.s.leave(who[2]);
                    who[2] = null;
                    coasting[0] = ((CoastingOrbit.At) o.record(a).orbit().stateAt(o.now())).state();
                    o.s.ok(o.s.operator(), "remove " + a);
                    check(helper, o.universe.players().get(inside.getId()) instanceof Place.Coasting,
                            "their place ended with the craft");
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> who[1] = o.player(inside)))
                .thenWaitUntil(o.until(() -> check(helper, o.regions.regionOf(who[1]) != null, "not back in a region")))
                .thenExecute(o.step(() -> {
                    AstroState there = o.regions.floatingState(who[1]);
                    StateVector craft = ((CoastingOrbit.At) new CoastingOrbit(coasting[0], Bodies.CATALOG)
                            .stateAt(o.now())).state().state();
                    double apart = there.state().position().minus(craft.position()).norm();
                    check(helper, Math.abs(apart - offset[0].length()) < 0.2, apart + " m from where the craft would be");
                    // The pilot was in the craft when it went: floating now, beside them.
                    check(helper, o.regions.regionOf(who[0]) == o.regions.regionOf(who[1]) && !who[0].isPassenger(),
                            "the pilot is not floating beside them, but at " + who[0].position() + " in "
                                    + o.regions.regionOf(who[0]) + ", state " + o.regions.floatingState(who[0])
                                    + " and they " + there);
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R5: outside the parking area without a place, and one whose data is not in space.
    // Its own batch, because it brings things near the entry point.
    @GameTest(template = "empty", batch = "regionEntry", timeoutTicks = 4000)
    public static void playersWithoutAPlaceStartAtTheEntryPoint(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 6);
        GameProfile lost = newProfile();
        GameProfile home = newProfile();
        ServerPlayer[] who = new ServerPlayer[2];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    who[0] = o.player(lost);
                    who[0].teleportTo(o.level, 5_000_000, 90, 5_000_000, 0, 0);
                    o.s.leave(who[0]);
                    who[1] = o.player(home);
                    o.s.leave(who[1]);
                    o.universe.players().put(home.getId(),
                            new Place.Coasting(new CoastingOrbit(o.state(Vector3.ZERO, Vector3.ZERO), Bodies.CATALOG)));
                }))
                .thenIdle(2)
                .thenExecute(o.step(() -> {
                    who[0] = o.player(lost);
                    who[1] = o.player(home);
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    check(helper, who[0].level() == o.level
                            && who[0].position().distanceTo(SpaceDimension.ENTRY) < 1e-6, "at " + who[0].position());
                    check(helper, who[1].level() != o.level && !o.universe.players().containsKey(home.getId()),
                            "a place outlived the player's leaving space");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R6: things leave the world with their surroundings and come back as they were.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void thingsAreLeftAndComeBack(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 7);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] pilot = new ServerPlayer[1];
        Entity[] things = new Entity[4];
        UUID[] ids = new UUID[4];
        AstroState[] was = new AstroState[1];
        helper.startSequence()
                .thenExecute(o.step(() -> pilot[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilot[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 centre = o.entity(a).position();
                    things[0] = o.item(centre.add(1, 0, 1), 5); // In the cabin.
                    things[1] = o.add(EntityType.COW, centre.add(20, 0, 0));
                    things[2] = o.add(EntityType.CHICKEN, centre.add(20, 1, 0));
                    check(helper, things[2].startRiding(things[1], true), "the chicken would not ride");
                    things[3] = o.item(centre.add(22, 0, 0), 9);
                    things[3].setDeltaMovement(0.01, 0, 0.02);
                    for (int i = 0; i < 4; i++) {
                        ids[i] = things[i].getUUID();
                    }
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    was[0] = o.state(o.regions.regionOf(o.record(a)), things[1].position(), things[1].getDeltaMovement());
                    o.s.leave(pilot[0]);
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    for (int i = 0; i < 4; i++) {
                        check(helper, o.copies(ids[i]) == 0, "thing " + i + " is still in the world");
                        check(helper, o.left(ids[i]) == (i == 2 ? 0 : 1), "thing " + i + " is not left once");
                    }
                    pilot[0] = o.pilot(a);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilot[0], a), "not seated")))
                .thenIdle(30)
                .thenExecute(o.step(() -> {
                    for (int i = 0; i < 4; i++) {
                        check(helper, o.copies(ids[i]) == 1 && o.left(ids[i]) == 0, "thing " + i + " is not back once");
                    }
                    check(helper, o.level.getEntity(ids[0]).position().distanceTo(o.entity(a).position().add(1, 0, 1))
                            < 0.05, "what was in the cabin is not");
                    check(helper, ((ItemEntity) o.level.getEntity(ids[3])).getItem().getCount() == 9, "another item");
                    Entity cow = o.level.getEntity(ids[1]);
                    check(helper, o.level.getEntity(ids[2]) instanceof Chicken chicken && chicken.getVehicle() == cow,
                            "the chicken does not ride any more");
                    StateVector wanted = ((CoastingOrbit.At) new CoastingOrbit(was[0], Bodies.CATALOG)
                            .stateAt(o.now())).state().state();
                    StateVector is = o.state(o.regions.regionOf(o.record(a)), cow.position(), cow.getDeltaMovement()).state();
                    check(helper, is.position().minus(wanted.position()).norm() < 0.1
                            && is.velocity().minus(wanted.velocity()).norm() < 0.02, "the cow did not coast on");
                    Vec3 throwing = o.level.getEntity(ids[3]).getDeltaMovement();
                    check(helper, throwing.subtract(cow.getDeltaMovement()).distanceTo(new Vec3(0.01, 0, 0.02)) < 1e-3,
                            "the thrown item moves at " + throwing);
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R6: a thing that comes into being where no chunk is loaded, as when a player who has just been
    // teleported throws something on a busy server. Minecraft keeps it there and shows it to nobody.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void thingsMadeWhereNoChunkIsLoadedAreKept(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 11);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] pilot = new ServerPlayer[1];
        UUID[] ids = new UUID[3];
        AstroState[] was = new AstroState[1];
        helper.startSequence()
                .thenExecute(o.step(() -> pilot[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(pilot[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 far = o.entity(a).position().add(1000, 0, 0);
                    check(helper, !o.level.isLoaded(BlockPos.containing(far)), "the chunk is loaded");
                    Entity item = o.item(far, 7);
                    item.setDeltaMovement(0.02, 0, 0.01);
                    Entity cow = EntityType.COW.create(o.level);
                    cow.moveTo(far.x + 3, far.y, far.z, 0, 0);
                    Entity chicken = EntityType.CHICKEN.create(o.level);
                    chicken.moveTo(cow.position());
                    check(helper, chicken.startRiding(cow, true), "the chicken would not ride");
                    o.level.addFreshEntityWithPassengers(cow);
                    o.things.add(cow);
                    ids[0] = item.getUUID();
                    ids[1] = cow.getUUID();
                    ids[2] = chicken.getUUID();
                    was[0] = o.state(o.regions.regionOf(o.record(a)), item.position(), item.getDeltaMovement());
                }))
                .thenIdle(3)
                .thenExecute(o.step(() -> {
                    for (int i = 0; i < 3; i++) {
                        check(helper, o.copies(ids[i]) == 0 && o.left(ids[i]) == (i == 2 ? 0 : 1),
                                "thing " + i + " is not left once");
                    }
                    pilot[0].stopRiding();
                    pilot[0].teleportTo(o.level, o.entity(a).getX() + 1000, o.entity(a).getY(), o.entity(a).getZ() + 8,
                            0, 0);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.copies(ids[0]) == 1 && o.copies(ids[1]) == 1,
                        "the things are not back")))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    for (int i = 0; i < 3; i++) {
                        check(helper, o.copies(ids[i]) == 1 && o.left(ids[i]) == 0, "thing " + i + " is not back once");
                    }
                    Entity item = o.level.getEntity(ids[0]);
                    StateVector wanted = ((CoastingOrbit.At) new CoastingOrbit(was[0], Bodies.CATALOG)
                            .stateAt(o.now())).state().state();
                    StateVector is = o.state(o.regions.regionOf(pilot[0]), item.position(), item.getDeltaMovement())
                            .state();
                    double off = is.position().minus(wanted.position()).norm();
                    check(helper, off < 0.1 && is.velocity().minus(wanted.velocity()).norm() < 0.02,
                            "the item did not coast on; it is " + off + " m off");
                    check(helper, o.level.getEntity(ids[2]).getVehicle() == o.level.getEntity(ids[1]),
                            "the chicken does not ride any more");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R6: made where no chunk is loaded, and none loads for as long as the region lasts, or in the
    // parking area. The file has such a thing from the tick in which it was made.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void thingsMadeWhereNoChunkIsLoadedOutliveTheirRegion(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 12);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] who = new ServerPlayer[2];
        Region[] ended = new Region[1];
        Vec3 parked = new Vec3(o.s.x + 0.5, 64, o.s.z + 5000.5);
        // Left before the region ends, made in the tick in which it ends, and in the parking area.
        Entity[] things = new Entity[3];
        UUID[] ids = new UUID[3];
        AstroState[] was = new AstroState[1];
        Runnable savedOnce = () -> {
            for (int i = 0; i < 3; i++) {
                long saved = o.saved(ids[i]);
                check(helper, o.copies(ids[i]) == 0 && saved == 1, "thing " + i + " is in the file " + saved + " times");
            }
        };
        helper.startSequence()
                .thenExecute(o.step(() -> who[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    ended[0] = o.regions.regionOf(o.record(a));
                    Vec3 far = o.entity(a).position().add(1000, 0, 0);
                    check(helper, !o.level.isLoaded(BlockPos.containing(far))
                            && !o.level.isLoaded(BlockPos.containing(parked)), "a chunk is loaded");
                    things[0] = o.item(far, 7);
                    things[2] = o.item(parked, 5);
                    for (int i = 0; i < 3; i += 2) {
                        ids[i] = things[i].getUUID();
                        check(helper, o.saved(ids[i]) == 1, "thing " + i + " is not in the file at once");
                    }
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    check(helper, o.left(ids[0]) == 1 && o.left(ids[2]) == 1, "not left once");
                    things[1] = o.item(o.entity(a).position().add(1000, 0, 300), 3);
                    ids[1] = things[1].getUUID();
                    was[0] = o.state(ended[0], things[1].position(), things[1].getDeltaMovement());
                    savedOnce.run();
                    o.s.leave(who[0]);
                    savedOnce.run();
                }))
                .thenIdle(1)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(o.record(a)) == null, "the region goes on");
                    savedOnce.run();
                }))
                .thenIdle(40)
                .thenExecute(o.step(() -> {
                    savedOnce.run();
                    who[0] = o.pilot(a);
                    who[1] = o.player();
                    who[1].teleportTo(o.level, parked.x, parked.y, parked.z + 8, 0, 0);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    who[0].stopRiding();
                    who[0].teleportTo(o.level, o.entity(a).getX() + 1000, o.entity(a).getY(), o.entity(a).getZ() + 8,
                            0, 0);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.copies(ids[0]) == 1 && o.copies(ids[2]) == 1,
                        "the things are not back")))
                .thenExecute(o.step(() -> who[0].teleportTo(o.level, who[0].getX(), who[0].getY(), who[0].getZ() + 300,
                        0, 0)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.copies(ids[1]) == 1, "the last is not back")))
                .thenExecute(o.step(() -> {
                    for (int i = 0; i < 3; i++) {
                        check(helper, o.copies(ids[i]) + o.left(ids[i]) == 1 && o.saved(ids[i]) == 1,
                                "thing " + i + " is not there once");
                    }
                    Entity item = o.level.getEntity(ids[1]);
                    StateVector wanted = ((CoastingOrbit.At) new CoastingOrbit(was[0], Bodies.CATALOG)
                            .stateAt(o.now())).state().state();
                    StateVector is = o.state(o.regions.regionOf(who[0]), item.position(), item.getDeltaMovement())
                            .state();
                    check(helper, is.position().minus(wanted.position()).norm() < 0.1
                            && is.velocity().minus(wanted.velocity()).norm() < 0.02, "it did not coast on");
                    check(helper, o.level.getEntity(ids[2]).position().distanceTo(parked) < 0.01, "the parked item moved");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R7, and R5 at a structure.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aStructureBeginsGrowsAndEnds(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 8);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        UUID[] visitor = new UUID[1];
        GameProfile near = newProfile();
        GameProfile far = newProfile();
        ServerPlayer[] who = new ServerPlayer[4];
        BlockPos[] first = new BlockPos[1];
        StructureRecord[] structure = new StructureRecord[1];
        Vec3[] at = new Vec3[2];
        helper.startSequence()
                .thenExecute(o.step(() -> who[0] = o.pilot(a)))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 centre = o.entity(a).position();
                    ItemEntity item = o.item(centre.add(0, 10, 0), 1);
                    first[0] = BlockPos.containing(centre.add(20, 0, 0));
                    who[1] = o.player(near);
                    who[1].teleportTo(o.level, first[0].getX() + 0.5, first[0].getY() + 5.9, first[0].getZ() + 0.5, 0, 0);
                    who[2] = o.player(far);
                    who[2].teleportTo(o.level, first[0].getX() + 0.5, first[0].getY() + 6.1, first[0].getZ() + 0.5, 0, 0);
                    TestClient.of(who[1]).read();
                    TestClient.of(who[2]).read();
                    // The first block, by command.
                    TestSupport.run(helper, o.s.operator(), "setblock " + first[0].getX() + " " + first[0].getY() + " "
                            + first[0].getZ() + " stone");
                    Region region = o.regions.regionOf(o.record(a));
                    structure[0] = region.structure();
                    check(helper, structure[0] != null, "no structure in the same tick");
                    check(helper, structure[0].anchor().equals(new Vector3(first[0].getX() + 0.5, first[0].getY() + 0.5,
                            first[0].getZ() + 0.5)) && region.anchor().equals(structure[0].anchor()), "wrong anchor");
                    check(helper, item.position().distanceTo(centre.add(0, 10, 0)) < 1e-3
                            && o.entity(a).position().distanceTo(centre) < 1e-3, "something moved");
                    // As it was when the block appeared, which within a tick is ahead of the clock.
                    long then = structure[0].orbit().anchor().t();
                    StateVector own = ((CoastingOrbit.At) structure[0].orbit().stateAt(then)).state().state();
                    StateVector craft = ((CoastingOrbit.At) o.record(a).orbit().stateAt(then)).state().state();
                    check(helper, own.velocity().minus(craft.velocity()).norm() < 1e-6, "not the craft's velocity");
                    o.level.setBlockAndUpdate(first[0].offset(17, 0, 3), Blocks.STONE.defaultBlockState());
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    StructureRecord.Box box = structure[0].box();
                    check(helper, box.minX() == first[0].getX() && box.maxX() == first[0].getX() + 17
                            && box.maxZ() == first[0].getZ() + 3 && box.maxY() == first[0].getY(), "box " + box);
                    Map<String, String> printed = printed(o, "structure record " + structure[0].id());
                    check(helper, printed.get("box").equals(box.minX() + " " + box.minY() + " " + box.minZ() + " "
                            + box.maxX() + " " + box.maxY() + " " + box.maxZ()), "printed " + printed);
                    at[0] = who[1].position();
                    at[1] = who[2].position();
                    o.s.leave(who[1]);
                    o.s.leave(who[2]);
                    check(helper, o.universe.players().get(near.getId()) instanceof Place.With with
                            && with.object().equals(structure[0].id()), "4.9 m away is not at the structure");
                    check(helper, o.universe.players().get(far.getId()) instanceof Place.Coasting,
                            "5.1 m away is at the structure");
                    // The last one: the region ends, the structure stays.
                    o.s.leave(who[0]);
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    check(helper, o.regions.regionOf(structure[0]) == null, "a region without players");
                    check(helper, printed(o, "structure record " + structure[0].id()).get("region").equals("none"),
                            "a region is printed");
                    who[1] = o.player(near);
                }))
                .thenWaitUntil(o.until(() -> check(helper, o.regions.regionOf(who[1]) != null, "not back")))
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(who[1]);
                    check(helper, region.structure() == structure[0] && region.anchor().equals(structure[0].anchor()),
                            "not at the structure");
                    check(helper, who[1].position().distanceTo(at[0]) < 0.01, "elsewhere: " + who[1].position());
                    // Someone else comes to it, and the region is theirs too.
                    visitor[0] = o.craft(new Vector3(0, 150, 0), new Vector3(0, -5, 0));
                    who[3] = o.pilot(visitor[0]);
                }))
                .thenWaitUntil(o.until(() -> check(helper, who[3].getVehicle() instanceof CraftEntity, "visitor not seated")))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.regions.regionOf(who[3]) == o.regions.regionOf(who[1]), "apart")))
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(who[3]);
                    check(helper, region.structure() == structure[0], "the structure went to the visitor");
                    check(helper, o.level.getBlockState(first[0]).is(Blocks.STONE), "the block moved");
                    // And the last block goes.
                    o.level.removeBlock(first[0], false);
                    o.level.removeBlock(first[0].offset(17, 0, 3), false);
                }))
                .thenIdle(20)
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(who[1]);
                    check(helper, structure[0].ended() && region != null && region.structure() == null
                            && region == o.regions.regionOf(who[3]), "the region did not go on without it");
                    check(helper, !listed(o, "structure list", structure[0].id()), "still listed");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    // R9.
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void theCommandsReport(GameTestHelper helper) {
        Orbiters o = new Orbiters(helper, 9);
        UUID a = o.craft(Vector3.ZERO, Vector3.ZERO);
        ServerPlayer[] who = new ServerPlayer[2];
        helper.startSequence()
                .thenExecute(o.step(() -> {
                    Map<String, String> craft = printed(o, "craft record " + a);
                    check(helper, craft.get("position").equals("none") && craft.get("region").equals("none"),
                            "in no region, but " + craft);
                    who[0] = o.pilot(a);
                }))
                .thenWaitUntil(o.slowlyUntil(() -> check(helper, o.seated(who[0], a), "not seated")))
                .thenExecute(o.step(() -> {
                    Vec3 by = o.entity(a).position().add(10, 0, 0);
                    who[1] = o.player();
                    who[1].teleportTo(o.level, by.x, by.y, by.z, 0, 0);
                }))
                .thenIdle(5)
                .thenExecute(o.step(() -> {
                    Region region = o.regions.regionOf(who[1]);
                    Map<String, String> r = printed(o, "region record " + region.id().toString().substring(0, 13));
                    check(helper, r.keySet().containsAll(List.of("id", "anchor", "time", "body", "origin",
                            "merge_distance", "split_distance", "craft", "players", "structure")) && r.size() == 10,
                            "region record prints " + r.keySet());
                    check(helper, r.get("id").equals(region.id().toString()) && r.get("craft").equals(a.toString())
                            && r.get("structure").equals("none") && r.get("body").equals(BodyCatalog.EARTH), r.toString());
                    check(helper, r.get("players").split(" ").length == 2, r.get("players"));
                    int v = o.regions.viewDistance();
                    check(helper, Double.parseDouble(r.get("merge_distance")) == Math.max(16 * v + 32, 96)
                            && Double.parseDouble(r.get("split_distance")) == Math.max(16 * v + 32, 96) + 128, r.toString());
                    Map<String, String> craft = printed(o, "craft record " + a);
                    check(helper, craft.get("region").equals(r.get("id")), "craft record: " + craft);
                    // The position from what is printed alone.
                    double[] origin = numbers(r.get("origin"));
                    double[] state = numbers(craft.get("state"));
                    double[] anchor = numbers(r.get("anchor"));
                    double[] position = numbers(craft.get("position"));
                    check(helper, Math.abs(anchor[0] + state[0] - origin[0] - position[0]) < 1e-3
                            && Math.abs(anchor[1] + state[2] - origin[2] - position[1]) < 1e-3
                            && Math.abs(anchor[2] - state[1] + origin[1] - position[2]) < 1e-3, "position does not follow");
                    for (ServerPlayer player : who) {
                        Map<String, String> p = printed(o, "region player " + player.getScoreboardName());
                        check(helper, p.keySet().containsAll(List.of("player", "region", "time", "position", "body",
                                "state")) && p.get("region").equals(r.get("id")), "region player prints " + p);
                    }
                    check(helper, listed(o, "region list", region.id()), "not listed");
                    check(helper, TestSupport.run(helper, o.s.operator().withPermission(1).withSuppressedOutput(),
                            "spacemod region list") == 0, "allowed without permission");
                    check(helper, TestSupport.run(helper, o.s.operator().withSuppressedOutput(),
                            "spacemod region record zz") == 0, "found a region that is not there");
                }))
                .thenExecute(o.step(o::close))
                .thenSucceed();
    }

    private static double[] numbers(String text) {
        return java.util.Arrays.stream(text.split(" ")).mapToDouble(Double::parseDouble).toArray();
    }

    private static Map<String, String> printed(Orbiters o, String command) {
        return o.s.say(command).lines().filter(line -> line.contains("="))
                .collect(Collectors.toMap(l -> l.substring(0, l.indexOf('=')), l -> l.substring(l.indexOf('=') + 1)));
    }

    private static boolean listed(Orbiters o, String command, UUID id) {
        return o.s.say(command).lines().anyMatch(line -> line.startsWith(id.toString().substring(0, 8)));
    }

    private RegionGameTests() {}
}
