package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.newProfile;
import static spacemod.gametest.TestSupport.server;

import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.OrbitTag;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.LeftGroup;
import spacemod.universe.Location;
import spacemod.universe.Place;
import spacemod.universe.Universe;
import spacemod.universe.UniverseFile;
import spacemod.universe.UniverseStartup;

/** Game tests for PERSIST-01; requirement numbers refer to its task spec. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PersistGameTests {
    /** The last instant of the universe clock (CORE-14 R7). */
    private static final long LIMIT = 1L << 62;

    // R8, R9.
    @GameTest(template = "empty")
    public static void universeFileIsReadStrictly(GameTestHelper helper) {
        CompoundTag data = sample(1234);
        CompoundTag again = UniverseFile.write(UniverseFile.read(data), new CompoundTag());
        check(helper, again.equals(data), "a round trip changed the data: " + again);

        List<Consumer<CompoundTag>> damages = List.of(
                t -> t.remove("Format"), t -> t.putLong("Format", 1), t -> t.putInt("Format", 0),
                t -> t.remove("Structures"), t -> t.remove("Players"), t -> t.remove("Left"), t -> t.remove("Taken"),
                t -> t.remove("Clock"), t -> t.putInt("Clock", 5), t -> t.putLong("Clock", -1),
                t -> t.remove("Craft"), t -> t.put("Craft", doubles(1)), t -> t.remove("Retired"),
                t -> craft(t).remove("Id"), t -> craft(t).putString("Representation", "spacemod:other"),
                // Where a craft is: exactly one of the two ways.
                t -> parked(t).putString("Dimension", "Not an ID"), t -> parked(t).putString("Dimension", "space"),
                t -> parked(t).putInt("Dimension", 1), t -> parked(t).remove("Dimension"),
                t -> parked(t).remove("Position"), t -> parked(t).put("Position", doubles(1, 2)),
                t -> parked(t).put("Position", doubles(1, 2, Double.NaN)),
                t -> parked(t).put("Trajectory", trajectory(t).copy()), t -> craft(t).remove("Trajectory"),
                t -> craft(t).putString("Dimension", "spacemod:space"), t -> craft(t).put("Position", doubles(1, 2, 3)),
                // Structures.
                t -> structure(t).remove("Id"), t -> structure(t).putUUID("Id", craft(t).getUUID("Id")),
                t -> structure(t).put("Id", t.getList("Retired", 11).get(0).copy()),
                t -> t.getList("Structures", 10).add(structure(t).copy()),
                t -> {
                    CompoundTag second = structure(t).copy();
                    second.putUUID("Id", UUID.randomUUID());
                    t.getList("Structures", 10).add(second); // In the same cell.
                },
                t -> structure(t).remove("Trajectory"), t -> structure(t).put("Anchor", doubles(1, 2)),
                t -> structure(t).put("Anchor", doubles(0.5, 128.5, 0.5)),
                t -> structure(t).put("Anchor", doubles(100_000.5, Double.POSITIVE_INFINITY, 0.5)),
                t -> structure(t).put("Blocks", new ListTag()), t -> structure(t).remove("Blocks"),
                t -> block(t).remove("Min"), t -> block(t).putIntArray("Max", new int[] {100_002, 129}),
                t -> block(t).putIntArray("Max", new int[] {99_999, 129, 3}),
                t -> block(t).putIntArray("Max", new int[] {100_020, 129, 3}),
                t -> structure(t).getList("Blocks", 10).add(block(t).copy()),
                // Players and places.
                t -> player(t, 0).remove("Player"), t -> player(t, 0).putUUID("Player", aboard(t).getUUID("Player")),
                t -> player(t, 0).putUUID("Player", player(t, 1).getUUID("Player")),
                t -> player(t, 0).remove("Trajectory"), t -> player(t, 0).put("Position", doubles(1, 2, 3)),
                t -> {
                    player(t, 0).remove("Trajectory");
                    player(t, 0).put("Position", doubles(1, 2, 3)); // Only left things can be at one.
                },
                t -> player(t, 0).putUUID("With", craft(t).getUUID("Id")), t -> player(t, 1).remove("Offset"),
                t -> player(t, 1).putUUID("With", UUID.randomUUID()),
                t -> player(t, 1).put("Offset", doubles(0, Double.NaN, 0)),
                // Things.
                t -> left(t, 0).remove("Position"), t -> left(t, 0).put("Trajectory", trajectory(t).copy()),
                t -> left(t, 0).put("Things", new ListTag()), t -> left(t, 0).remove("Things"),
                t -> left(t, 1).putUUID("With", UUID.randomUUID()), t -> thing(t).remove("Offset"),
                t -> thing(t).put("Offset", doubles(0, 0, Double.NEGATIVE_INFINITY)), t -> thing(t).remove("Entity"),
                t -> thing(t).getCompound("Entity").remove("id"), t -> thing(t).getCompound("Entity").putInt("id", 3),
                t -> t.put("Taken", doubles(1)),
                t -> craft(t).put("Rotation", doubles(0, 0, 0, 1.00001)), t -> craft(t).putDouble("Fuel", 200.5),
                t -> craft(t).putFloat("Fuel", 1), t -> craft(t).remove("Aboard"),
                t -> craft(t).putByte("InfiniteFuel", (byte) 2), t -> craft(t).putInt("InfiniteFuel", 1),
                t -> craft(t).putString("InfiniteFuel", "true"),
                t -> aboard(t).putInt("Seat", 4), t -> aboard(t).remove("Player"),
                t -> craft(t).getList("Aboard", 10).add(aboard(t).copy()),
                t -> craft(t).putString("Trajectory", "no"), t -> trajectory(t).putInt("Version", 2),
                t -> trajectory(t).putString("Model", "other"), t -> trajectory(t).putString("Body", "spacemod:mars"),
                t -> trajectory(t).putInt("Time", 0), t -> trajectory(t).remove("VZ"),
                t -> trajectory(t).putDouble("X", Double.POSITIVE_INFINITY),
                t -> trajectory(t).putByte("AccuracyLost", (byte) 2),
                t -> t.getList("Craft", 10).add(craft(t).copy()),
                t -> t.getList("Retired", 11).add(NbtUtils.createUUID(craft(t).getUUID("Id"))));
        for (int i = 0; i < damages.size(); i++) {
            CompoundTag damaged = data.copy();
            damages.get(i).accept(damaged);
            try {
                UniverseFile.read(damaged);
                helper.fail("damage " + i + " was accepted: " + damaged);
            } catch (UniverseFile.Invalid expected) {
                check(helper, !expected.laterFormat, "damage " + i + " was taken for a later format");
            }
        }
        // Of a later build: another Format, or a craft where this one knows of none (REGION-04 R10).
        List<Consumer<CompoundTag>> laters = List.of(t -> t.putInt("Format", 3),
                t -> parked(t).putString("Dimension", "minecraft:overworld"),
                t -> {
                    parked(t).putString("Dimension", "spacemod:moon/surface");
                    t.remove("Taken"); // What else a later build changed is not judged.
                });
        for (int i = 0; i < laters.size(); i++) {
            CompoundTag later = data.copy();
            laters.get(i).accept(later);
            try {
                UniverseFile.read(later);
                helper.fail("later file " + i + " was accepted");
            } catch (UniverseFile.Invalid expected) {
                check(helper, expected.laterFormat, "later file " + i + " was taken for damage: " + expected);
            }
        }
        helper.succeed();
    }

    // REGION-04 R10: what the build before wrote.
    @GameTest(template = "empty")
    public static void theFormerFormatIsStillRead(GameTestHelper helper) {
        CompoundTag old = formerSample(1_000_000);
        Universe universe = UniverseFile.read(old);
        check(helper, universe.structures().isEmpty() && universe.players().isEmpty() && universe.left().isEmpty()
                && universe.taken().isEmpty(), "something came from nowhere");
        CraftRecord orbiting = universe.craft(craft(old).getUUID("Id")).orElseThrow();
        check(helper, orbiting.position() == null && orbiting.orbit().anchor().t() == 100
                && orbiting.orbit().accuracyLost() && orbiting.fuelKg() == 150, "the orbiting craft changed");
        CraftRecord parked = universe.craft(parked(old).getUUID("Id")).orElseThrow();
        check(helper, parked.orbit() == null && parked.position().equals(new Vec(1.25, 64, -3)), "the other changed");
        CompoundTag now = UniverseFile.write(universe, new CompoundTag());
        check(helper, now.getInt("Format") == 2 && !craft(now).contains("Dimension")
                && !craft(now).contains("Position") && parked(now).getString("Dimension").equals("spacemod:space"),
                "not written in the new format: " + now);
        check(helper, craft(now).getCompound("Trajectory").equals(craft(old).getCompound("Trajectory")),
                "the trajectory changed");
        for (Consumer<CompoundTag> damage : List.<Consumer<CompoundTag>>of(
                t -> craft(t).putString("Dimension", "minecraft:overworld"), t -> craft(t).remove("Position"),
                t -> parked(t).remove("Dimension"))) {
            CompoundTag damaged = old.copy();
            damage.accept(damaged);
            invalid(helper, damaged, "a damaged former file");
        }
        helper.succeed();
    }

    // R8, R10.
    @GameTest(template = "empty")
    public static void startupFallsBackRefusesOrMigrates(GameTestHelper helper) {
        try {
            Path dir = Files.createTempDirectory("persist01");
            Path file = dir.resolve("spacemod_universe.dat");
            Path previous = dir.resolve("spacemod_universe.dat_old");
            Path oldClock = dir.resolve("spacemod_clock.dat");

            UniverseStartup.prepare(dir);
            check(helper, !Files.exists(file), "a new world was given a file before it was saved");

            // A valid previous copy stands in for a damaged or missing file.
            write(previous, sample(77));
            Files.writeString(file, "junk");
            UniverseStartup.prepare(dir);
            check(helper, UniverseFile.read(file).micros() == 77, "the previous copy was not restored");
            try (Stream<Path> files = Files.list(dir)) {
                Path kept = files.filter(p -> p.getFileName().toString()
                        .startsWith("spacemod_universe.dat_corrupted_")).findFirst().orElseThrow();
                check(helper, Files.readString(kept).equals("junk"), "the damaged bytes were not kept");
            }
            Files.delete(file);
            UniverseStartup.prepare(dir);
            check(helper, UniverseFile.read(file).micros() == 77, "a missing file was not restored");

            // Neither usable, or a later format: refuse and change nothing.
            refuses(helper, dir, bytes("junk"), bytes("other junk"));
            refuses(helper, dir, bytes("junk"), null);
            refuses(helper, dir, null, bytes("junk"));
            CompoundTag later = sample(5);
            later.putInt("Format", 3);
            write(file, later);
            refuses(helper, dir, Files.readAllBytes(file), Files.readAllBytes(previousWith(previous, 9)));
            CompoundTag landed = sample(5);
            parked(landed).putString("Dimension", "minecraft:overworld");
            write(file, landed);
            refuses(helper, dir, Files.readAllBytes(file), Files.readAllBytes(previousWith(previous, 9)));
            byte[] truncated = Arrays.copyOf(Files.readAllBytes(previous), (int) Files.size(previous) - 4);
            refuses(helper, dir, truncated, null);

            // The old clock file.
            Files.delete(file);
            Files.deleteIfExists(previous);
            Files.writeString(oldClock, "junk");
            refuses(helper, dir, null, null);
            check(helper, Files.readString(oldClock).equals("junk"), "the old clock file changed");
            CompoundTag clock = new CompoundTag();
            for (long outside : new long[] {-1, LIMIT + 1}) {
                clock.putLong("micros", outside);
                write(oldClock, clock);
                refuses(helper, dir, null, null);
            }
            clock.putLong("micros", 4321);
            write(oldClock, clock);
            UniverseStartup.prepare(dir);
            check(helper, UniverseFile.read(file).micros() == 4321, "the old clock was not carried over");
            check(helper, !Files.exists(oldClock) && Files.exists(dir.resolve("spacemod_clock.dat.migrated")),
                    "the old clock file was not renamed");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        helper.succeed();
    }

    // R4, R8: each write keeps the one before.
    @GameTest(template = "empty", batch = "persistSave")
    public static void savingKeepsThePreviousCopy(GameTestHelper helper) {
        Path folder = server(helper).getWorldPath(LevelResource.ROOT).resolve("data");
        long first = save(helper);
        helper.runAfterDelay(5, () -> {
            long second = save(helper);
            check(helper, UniverseFile.read(folder.resolve("spacemod_universe.dat")).micros() == second,
                    "the file is not the last save");
            check(helper, UniverseFile.read(folder.resolve("spacemod_universe.dat_old")).micros() == first,
                    "the previous copy is not the save before");
            helper.succeed();
        });
    }

    // R1, R2, R3, R6, and REGION-04 R1 and R9: an orbiting craft without a region has no place.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void anUnloadedCraftKeepsItsRecordAndComesBack(GameTestHelper helper) {
        Scene s = new Scene(helper, 401);
        UUID[] id = new UUID[1];
        Map<String, String>[] before = newMaps(1);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 33")))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    id[0] = s.craftAt(0).craftId();
                    check(helper, record(s, id[0]).get("position").equals(s.x + " 64.0 " + s.z), "not where it spawned");
                    s.ok(s.operator(), "orbit " + id[0] + " earth circular " + s.altitude);
                    before[0] = record(s, id[0]);
                    check(helper, before[0].get("loaded").equals("true"), "gone before its region was ready");
                    check(helper, before[0].get("region").equals("none") && before[0].get("position").equals("none"),
                            "in a region at once");
                    s.unload();
                }))
                .thenWaitUntil(() -> check(helper, record(s, id[0]).get("loaded").equals("false"), "still loaded"))
                .thenExecute(s.step(() -> {
                    Map<String, String> unloaded = record(s, id[0]);
                    for (String key : new String[] {"position", "region", "rotation", "fuel_kg", "anchor_state"}) {
                        check(helper, unloaded.get(key).equals(before[0].get(key)), key + " changed on unloading");
                    }
                    check(helper, !unloaded.get("state").equals(before[0].get("state")), "it stopped moving");
                    String line = s.ok(s.operator(), "list").lines()
                            .filter(l -> l.startsWith(id[0].toString().substring(0, 8))).findFirst().orElseThrow();
                    check(helper, line.contains("unloaded"), "list says " + line);
                    for (String command : new String[] {"move " + id[0] + " 1 0 0", "stop " + id[0],
                            "spin " + id[0] + " yaw 1"}) {
                        s.refused(s.operator(), command, "unloaded");
                    }
                    s.ok(s.operator(), "orbit " + id[0] + " moon circular 100");
                    s.ok(s.operator(), "orbit " + id[0] + " info");
                    s.ok(s.operator(), "set " + id[0] + " fuel 0");
                    check(helper, record(s, id[0]).get("infinite_fuel").equals("false"), "infinite from the start");
                    s.ok(s.operator(), "set " + id[0] + " infinite-fuel on");
                    Map<String, String> set = record(s, id[0]);
                    check(helper, set.get("infinite_fuel").equals("true") && set.get("fuel_kg").equals("200.0"),
                            "switching on did not fill the empty tank: " + set);
                    s.ok(s.operator(), "set " + id[0] + " fuel 75");
                    before[0] = record(s, id[0]);
                    check(helper, before[0].get("body").equals("spacemod:moon"), "not placed while unloaded");
                    check(helper, before[0].get("loaded").equals("false"), "a command loaded it");
                    s.ok(s.operator(), "orbit " + id[0] + " clear");
                    s.another();
                    Vec at = universe(s).craft(id[0]).orElseThrow().position();
                    s.players.get(0).teleportTo(s.level, at.x(), at.y(), at.z(), 0, 0);
                }))
                .thenWaitUntil(() -> check(helper, record(s, id[0]).get("loaded").equals("true"), "not back"))
                .thenExecute(s.step(() -> {
                    Map<String, String> back = record(s, id[0]);
                    check(helper, back.get("trajectory").equals("none") && back.get("region").equals("none"),
                            "still orbiting: " + back);
                    for (String key : new String[] {"rotation", "fuel_kg", "infinite_fuel"}) {
                        check(helper, back.get(key).equals(before[0].get(key)), key + " changed on reloading");
                    }
                    Vec at = universe(s).craft(id[0]).orElseThrow().position();
                    check(helper, at.y() == 64 && Math.hypot(at.x() - 0.5, at.z() - 0.5) >= 16 + 13 / 2.0
                            && Math.hypot(at.x(), at.z()) < 40_000, "parked at " + at);
                    check(helper, s.craft().size() == 1, "expected one entity for one record");
                    s.ok(s.operator(), "remove " + id[0]);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R1, R2: one entity per record, only remove and kill destroy, no change of dimension.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void copiesDiscardsKillsAndDimensionChanges(GameTestHelper helper) {
        Scene s = new Scene(helper, 402);
        UUID[] id = new UUID[1];
        CompoundTag[] copy = new CompoundTag[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    id[0] = craft.craftId();
                    copy[0] = TestSupport.entityData(craft);
                    copy[0].putUUID("UUID", UUID.randomUUID());
                    check(helper, !s.level.addFreshEntity(load(s, copy[0])), "a second entity was accepted");
                    check(helper, craft.board(s.player, 2) == null, "could not sit");
                    check(helper, craft.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(
                            server(helper).overworld(), Vec3.ZERO, Vec3.ZERO, 0, 0,
                            net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING)) == null,
                            "it changed dimension");
                    TestSupport.run(helper, s.operator(),
                            "execute in minecraft:overworld run tp " + craft.getUUID() + " 0 100 0");
                    check(helper, !craft.isRemoved() && s.player.getVehicle() == craft,
                            "a refused dimension change disturbed the craft or its rider");
                    craft.discard();
                    check(helper, record(s, id[0]).get("loaded").equals("false"), "discarded but still loaded");
                    check(helper, universe(s).craftAboard(s.player.getUUID()).isPresent(),
                            "discarding the entity ended being aboard");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, s.craft().size() == 1 && craft.craftId().equals(id[0]), "not back once");
                    check(helper, craft.seatOf(s.player) == 2, "the rider was not seated again");
                    craft.kill();
                    check(helper, universe(s).craft(id[0]).isEmpty() && universe(s).retired(id[0]),
                            "kill did not destroy the craft");
                    check(helper, !s.player.isPassenger(), "still seated in a destroyed craft");
                    copy[0].putUUID("UUID", UUID.randomUUID());
                    check(helper, !s.level.addFreshEntity(load(s, copy[0])), "a retired ID came back");
                    check(helper, universe(s).craft(id[0]).isEmpty(), "a retired ID got a record");

                    // /summon is another way in: its craft gets a record where it was summoned.
                    Vec3 at = s.at(0, 0, 8);
                    TestSupport.run(helper, s.operator(), "summon spacemod:craft " + at.x + " " + at.y + " " + at.z);
                }))
                .thenIdle(3)
                .thenExecute(s.step(() -> {
                    CraftEntity summoned = s.craftAt(8);
                    CraftRecord record = universe(s).craft(summoned.craftId()).orElseThrow();
                    check(helper, record.position().equals(new Vec(s.x, 64, s.z + 8)), "at " + record.position());
                    check(helper, record.entity() == summoned, "the record has another entity");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R10: a craft read from a chunk stays in it until the universe file holds it.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void aCraftOfAnEarlierBuildIsAdopted(GameTestHelper helper) {
        Scene s = new Scene(helper, 403);
        CraftEntity[] old = new CraftEntity[1];
        s.start()
                .thenExecute(s.step(() -> {
                    old[0] = CraftEntity.create(s.level, new CraftPose(new Vec(s.x, 64, s.z), Quat.ofYaw(20)));
                    s.level.addLegacyChunkEntities(Stream.of(old[0]));
                    check(helper, universe(s).craft(old[0].craftId()).isPresent(), "no record");
                    check(helper, old[0].save(new CompoundTag()), "not kept in its chunk before the file");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    check(helper, !old[0].save(new CompoundTag()), "still written to its chunk");
                    Universe saved = UniverseFile.read(server(helper).getWorldPath(LevelResource.ROOT)
                            .resolve("data").resolve("spacemod_universe.dat"));
                    check(helper, saved.craft(old[0].craftId()).isPresent(), "not in the file");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R5.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void absentPlayersDoNotBlockSeatsAndComeBack(GameTestHelper helper) {
        Scene s = new Scene(helper, 404);
        GameProfile profile = newProfile();
        ServerPlayer[] away = new ServerPlayer[1];
        CraftEntity[] craft = new CraftEntity[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    craft[0] = s.craftAt(0);
                    away[0] = s.join(profile);
                    away[0].teleportTo(s.level, s.x, 64, s.z, 0, 0);
                    check(helper, craft[0].board(away[0], 0) == null, "could not sit");
                    s.leave(away[0]);
                    Map<String, String> record = record(s, craft[0].craftId());
                    check(helper, record.get("seat0").equals("free"), "seat0=" + record.get("seat0"));
                    check(helper, record.get("absent").equals(profile.getId() + ":0"), record.get("absent"));
                    check(helper, craft[0].board(s.player, 0) == null, "an absent player blocked the seat");
                    away[0] = s.join(profile);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, craft[0].seatOf(away[0]) == 1, "not in the lowest free seat");
                    check(helper, away[0].getDeltaMovement().equals(Vec3.ZERO), "drifting");
                    // Now with no seat left.
                    s.leave(away[0]);
                    for (int seat = 1; seat < 4; seat++) {
                        check(helper, craft[0].board(s.another(), seat) == null, "could not fill " + seat);
                    }
                    away[0] = s.join(profile);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, !away[0].isPassenger(), "seated with no seat free");
                    check(helper, universe(s).craftAboard(profile.getId()).isEmpty(), "still aboard");
                    check(helper, away[0].position().distanceTo(s.at(0, 0, 0)) < 8, "not put in the cabin");
                    s.refused(s.operator(), "unseat " + away[0].getScoreboardName(), "not seated");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R5, R6.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void destroyedWhileAbsentAndEndingBeingAboard(GameTestHelper helper) {
        Scene s = new Scene(helper, 405);
        GameProfile profile = newProfile();
        ServerPlayer[] away = new ServerPlayer[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    s.player.setShiftKeyDown(false);
                    check(helper, craft.board(s.player, 1) == null, "could not sit");
                    s.player.stopRiding();
                    check(helper, universe(s).craftAboard(s.player.getUUID()).isEmpty(), "aboard after getting up");
                    check(helper, craft.board(s.player, 1) == null, "could not sit again");
                    TestSupport.run(helper, s.operator(), "tp " + s.player.getScoreboardName() + " " + s.coords(0, 0, 30));
                    check(helper, universe(s).craftAboard(s.player.getUUID()).isEmpty(), "aboard after teleport");

                    away[0] = s.join(profile);
                    away[0].teleportTo(s.level, s.x, 64, s.z, 0, 0);
                    check(helper, craft.board(away[0], 0) == null, "could not sit");
                    s.leave(away[0]);
                    s.ok(s.operator(), "remove " + craft.craftId());
                    away[0] = s.join(profile);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, away[0].isAlive() && !away[0].isPassenger(), "not alive and on foot");
                    check(helper, away[0].getHealth() == away[0].getMaxHealth(), "harmed");
                    check(helper, away[0].position().distanceTo(s.at(0, 0, 0)) < 8, "moved to " + away[0].position());
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R2, R5: brought to a craft that is not loaded, far from where they were saved.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void aPlayerIsBroughtToAnUnloadedCraft(GameTestHelper helper) {
        Scene s = new Scene(helper, 406);
        GameProfile profile = newProfile();
        ServerPlayer[] away = new ServerPlayer[1];
        UUID[] id = new UUID[1];
        long[] joined = new long[1];
        Vec3 elsewhere = s.elsewhere();
        Vec far = new Vec(elsewhere.x, elsewhere.y, elsewhere.z);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    id[0] = craft.craftId();
                    away[0] = s.join(profile);
                    away[0].teleportTo(s.level, s.x, 64, s.z, 0, 0);
                    check(helper, craft.board(away[0], 3) == null, "could not sit");
                    s.leave(away[0]);
                    craft.discard();
                    universe(s).craft(id[0]).orElseThrow().setLocation(
                            new Location.InDimension(SpaceDimension.KEY, far));
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, record(s, id[0]).get("loaded").equals("false"), "loaded with nobody there");
                    joined[0] = universe(s).micros();
                    away[0] = s.join(profile);
                }))
                .thenWaitUntil(() -> {
                    TestClient.awaitRealTick(helper);
                    // No longer than it may take: a test that waits for its own time limit waits for 17 minutes.
                    check(helper, away[0].getVehicle() instanceof CraftEntity
                            || universe(s).micros() - joined[0] > 100 * 50_000, "not yet seated");
                })
                .thenExecute(s.step(() -> {
                    check(helper, universe(s).craft(id[0]).isPresent(), "the craft is gone");
                    check(helper, universe(s).micros() - joined[0] <= 100 * 50_000, "not seated in 100 ticks");
                    check(helper, away[0].getVehicle() instanceof CraftEntity c
                            && c.craftId().equals(id[0]) && c.seatOf(away[0]) == 3, "in another seat");
                    check(helper, away[0].position().distanceTo(new Vec3(far.x(), far.y(), far.z())) < 8, "not there");
                    s.ok(s.operator(), "remove " + id[0]);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R8, R9: the ranges of the saved times.
    @GameTest(template = "empty")
    public static void timesOutOfRangeAreDamagedData(GameTestHelper helper) {
        long clock = 1_000_000;
        for (long time : new long[] {0, clock, clock + 50_000}) {
            UniverseFile.read(timed(clock, time));
        }
        for (long time : new long[] {0, LIMIT, LIMIT + 50_000}) {
            UniverseFile.read(timed(LIMIT, time));
        }
        invalid(helper, timed(LIMIT, LIMIT + 50_001), "Time past the clock limit");
        for (long time : new long[] {Long.MIN_VALUE, -9_000_000_000_000_000_000L, -1, clock + 50_001, Long.MAX_VALUE}) {
            invalid(helper, timed(clock, time), "Time " + time);
        }
        for (long late : new long[] {LIMIT + 1, Long.MAX_VALUE}) {
            invalid(helper, timed(late, late), "Clock " + late);
        }
        helper.succeed();
    }

    // R9.
    @GameTest(template = "empty")
    public static void theClockStopsAtItsLimit(GameTestHelper helper) {
        Universe universe = UniverseFile.read(sample(LIMIT - 70_000));
        for (long expected : new long[] {LIMIT - 20_000, LIMIT, LIMIT}) {
            universe.advanceClock();
            check(helper, universe.micros() == expected, "the clock is at " + universe.micros());
        }
        helper.succeed();
    }

    // CORE-14 R4, R7 and R8: however far the clock has run from the saved states, they are what the
    // file held, nothing moves them, and computing from them takes no longer.
    @GameTest(template = "empty")
    public static void anyTimeSinceTheSavedStateIsAccepted(GameTestHelper helper) {
        for (long clock : new long[] {40 * 86_400_000_000L, 1L << 53, LIMIT - 5 * 50_000}) {
            CompoundTag data = sample(clock);
            trajectory(data).putLong("Time", 0);
            trajectory(data).putBoolean("AccuracyLost", false);
            // REGION-04: a structure, a player who is away and a left group are on orbits too.
            for (CompoundTag holder : List.of(data.getList("Structures", 10).getCompound(0),
                    data.getList("Players", 10).getCompound(0), data.getList("Left", 10).getCompound(2))) {
                holder.getCompound("Trajectory").putLong("Time", 0);
                holder.getCompound("Trajectory").putBoolean("AccuracyLost", false);
            }
            ListTag crafts = data.getList("Craft", 10);
            for (int i = 1; i < 100; i++) {
                CompoundTag another = craft(data).copy();
                another.putUUID("Id", UUID.randomUUID());
                another.put("Aboard", new ListTag());
                crafts.add(another);
            }
            long started = System.nanoTime();
            Universe universe = UniverseFile.read(data);
            for (int tick = 0; tick < 5; tick++) {
                universe.advanceClock();
                List<CoastingOrbit> orbits = new ArrayList<>();
                universe.crafts().stream().map(CraftRecord::orbit).filter(orbit -> orbit != null).forEach(orbits::add);
                universe.structures().values().forEach(structure -> orbits.add(structure.orbit()));
                Stream.concat(universe.players().values().stream(), universe.left().stream().map(LeftGroup::place))
                        .forEach(place -> {
                            if (place instanceof Place.Coasting coasting) {
                                orbits.add(coasting.orbit());
                            }
                        });
                check(helper, orbits.size() == 103, orbits.size() + " orbits");
                for (CoastingOrbit orbit : orbits) {
                    check(helper, orbit.stateAt(universe.micros()) instanceof CoastingOrbit.At at
                            && at.accuracyGuaranteed(), "no guaranteed state at " + universe.micros());
                }
            }
            long millis = (System.nanoTime() - started) / 1_000_000;
            check(helper, millis < 1000, "103 orbits took " + millis + " ms at " + clock);
            data.putLong("Clock", clock + 5 * 50_000);
            check(helper, UniverseFile.write(universe, new CompoundTag()).equals(data), "a saved number changed");
        }
        helper.succeed();
    }

    // R10: whatever an earlier save holds, the universe file stays valid.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void anEarlierBuildsBadTimeIsNotCarriedOver(GameTestHelper helper) {
        Scene s = new Scene(helper, 407);
        s.start()
                .thenExecute(s.step(() -> {
                    long now = universe(s).micros();
                    for (long time : new long[] {Long.MAX_VALUE, now + 600_000_000L}) {
                        CraftRecord craft = adopt(s, time);
                        check(helper, craft.orbit() != null && craft.orbit().anchor().t() == now,
                                time + " was not brought back to the clock");
                        check(helper, craft.orbit().accuracyLost(), time + " kept its accuracy");
                    }
                    CraftRecord tickAhead = adopt(s, now + 50_000);
                    check(helper, tickAhead.orbit().anchor().t() == now + 50_000 && !tickAhead.orbit().accuracyLost(),
                            "a time one tick ahead was changed");
                    for (long time : new long[] {Long.MIN_VALUE, -1}) {
                        check(helper, adopt(s, time).orbit() == null, "an orbit at " + time + " was kept");
                    }
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R10: a craft an earlier build let out of space is left alone, so its bad time stalls nothing.
    @GameTest(template = "empty")
    public static void anUnmanagedCraftsOrbitIsNotAdvanced(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        CraftEntity made = CraftEntity.create(helper.getLevel(),
                new CraftPose(new Vec(at.getX(), at.getY(), at.getZ()), Quat.ofYaw(0)));
        CompoundTag tag = new CompoundTag();
        check(helper, made.save(tag), "not saved");
        tag.put("CraftOrbit", orbitAt(Long.MIN_VALUE));
        CraftEntity old = (CraftEntity) net.minecraft.world.entity.EntityType.create(tag, helper.getLevel())
                .orElseThrow();
        helper.getLevel().addLegacyChunkEntities(Stream.of(old));
        // Called here: the overworld, with nobody in it, does not always tick its entities.
        old.tick();
        check(helper, old.orbit().orElseThrow().anchor().t() == Long.MIN_VALUE, "its orbit was advanced");
        check(helper, Universe.of(server(helper)).craft(old.craftId()).isEmpty(), "it got a record");
        old.discard();
        helper.succeed();
    }

    // R7 as CORE-14 R7 replaces it: time passing never loses accuracy, a burn from an orbit outside
    // core's supported range (here eccentricity 15) does.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void onlyABurnLosesAccuracy(GameTestHelper helper) {
        Scene s = new Scene(helper, 409);
        AstroState[] placed = new AstroState[1];
        FuelCommandGameTests.ignite(s, "fuel 150", "infinite-fuel off", new AstroState[1])
                .thenExecuteAfter(3, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, !craft.orbit().orElseThrow().accuracyLost(), "a guaranteed burn lost accuracy");
                    placed[0] = new AstroState(BodyCatalog.EARTH, universe(s).micros(),
                            new StateVector(new Vector3(7e6, 0, 0), new Vector3(0, 30_000, 0)));
                    craft.placeInOrbit(placed[0]);
                }))
                .thenIdle(3)
                .thenExecute(s.step(() -> {
                    CoastingOrbit orbit = s.craftAt(0).orbit().orElseThrow();
                    check(helper, orbit.anchor().equals(placed[0]) && !orbit.accuracyLost(), "coasting changed it");
                    FuelCommandGameTests.light(s, s.craftAt(0));
                }))
                .thenExecuteAfter(3, s.step(() -> {
                    CoastingOrbit orbit = s.craftAt(0).orbit().orElseThrow();
                    check(helper, orbit.anchor().t() > placed[0].t(), "it did not burn");
                    check(helper, orbit.accuracyLost(), "the burn kept an accuracy it does not have");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // R4: an autosave comes after the entities' tick and before the clock advances.
    @GameTest(template = "empty", batch = "persistBurnSave", timeoutTicks = 20000)
    public static void aSaveAfterABurnIsFromOneMoment(GameTestHelper helper) {
        Scene s = new Scene(helper, 408);
        AstroState[] start = new AstroState[1];
        FuelCommandGameTests.ignite(s, "fuel 150", "infinite-fuel off", start)
                .thenExecuteAfter(3, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    double fuel = universe(s).craft(craft.craftId()).orElseThrow().fuelKg();
                    check(helper, fuel < 150, "it did not burn");
                    long clock = save(helper);
                    Universe saved = UniverseFile.read(server(helper).getWorldPath(LevelResource.ROOT)
                            .resolve("data").resolve("spacemod_universe.dat"));
                    CraftRecord record = saved.craft(craft.craftId()).orElseThrow();
                    check(helper, saved.micros() == clock && record.orbit().anchor().t() == clock,
                            "clock " + saved.micros() + " but craft at " + record.orbit().anchor().t());
                    check(helper, record.fuelKg() == fuel, "saved fuel " + record.fuelKg() + ", had " + fuel);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static Universe universe(Scene s) {
        return Universe.of(server(s.helper));
    }

    private static Map<String, String> record(Scene s, UUID id) {
        return s.ok(s.operator(), "record " + id).lines().filter(line -> line.contains("="))
                .collect(Collectors.toMap(l -> l.substring(0, l.indexOf('=')), l -> l.substring(l.indexOf('=') + 1)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String>[] newMaps(int n) {
        return new Map[n];
    }

    private static CraftEntity load(Scene s, CompoundTag tag) {
        return (CraftEntity) net.minecraft.world.entity.EntityType.create(tag, s.level).orElseThrow();
    }

    private static long save(GameTestHelper helper) {
        long live = Universe.of(server(helper)).micros();
        check(helper, server(helper).saveEverything(true, true, true), "world did not save");
        IOUtilities.waitUntilIOWorkerComplete();
        return live;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Sets the two files (null: absent), and checks that startup refuses and leaves them so. */
    private static void refuses(GameTestHelper helper, Path dir, byte[] file, byte[] previous) throws IOException {
        Path[] paths = {dir.resolve("spacemod_universe.dat"), dir.resolve("spacemod_universe.dat_old")};
        byte[][] contents = {file, previous};
        for (int i = 0; i < 2; i++) {
            if (contents[i] == null) {
                Files.deleteIfExists(paths[i]);
            } else {
                Files.write(paths[i], contents[i]);
            }
        }
        try {
            UniverseStartup.prepare(dir);
            helper.fail("startup was not refused");
        } catch (IllegalStateException expected) {
            for (int i = 0; i < 2; i++) {
                check(helper, contents[i] == null ? !Files.exists(paths[i])
                        : Arrays.equals(contents[i], Files.readAllBytes(paths[i])), paths[i] + " changed");
            }
        }
    }

    private static Path previousWith(Path previous, long clock) throws IOException {
        write(previous, sample(clock));
        return previous;
    }

    private static void write(Path file, CompoundTag data) throws IOException {
        CompoundTag root = new CompoundTag();
        root.put("data", data);
        NbtUtils.addCurrentDataVersion(root);
        NbtIo.writeCompressed(root, file);
    }

    /** One of everything: craft 0 orbits, craft 1 is parked. */
    private static CompoundTag sample(long clock) {
        CompoundTag data = formerSample(clock);
        data.putInt("Format", 2);
        craft(data).remove("Dimension");
        craft(data).remove("Position");

        CompoundTag structure = new CompoundTag();
        structure.putUUID("Id", UUID.randomUUID());
        structure.put("Trajectory", trajectory(data).copy());
        structure.put("Anchor", doubles(100_000.5, 128.5, 0.5));
        CompoundTag block = new CompoundTag();
        block.putIntArray("Min", new int[] {100_000, 128, 0});
        block.putIntArray("Max", new int[] {100_002, 129, 3});
        structure.put("Blocks", list(block));
        data.put("Structures", list(structure));

        CompoundTag coasting = new CompoundTag();
        coasting.putUUID("Player", UUID.randomUUID());
        coasting.put("Trajectory", trajectory(data).copy());
        CompoundTag inside = new CompoundTag();
        inside.putUUID("Player", UUID.randomUUID());
        inside.putUUID("With", craft(data).getUUID("Id"));
        inside.put("Offset", doubles(1, -0.5, 2));
        data.put("Players", list(coasting, inside));

        CompoundTag parked = new CompoundTag();
        parked.put("Position", doubles(10, 64, 10));
        parked.put("Things", list(thing("minecraft:cow", 0), thing("othermod:gone", 3)));
        CompoundTag docked = new CompoundTag();
        docked.putUUID("With", structure.getUUID("Id"));
        docked.put("Things", list(thing("minecraft:item", 1)));
        CompoundTag adrift = new CompoundTag();
        adrift.put("Trajectory", trajectory(data).copy());
        adrift.put("Things", list(thing("minecraft:item", 0)));
        data.put("Left", list(parked, docked, adrift));
        ListTag taken = new ListTag();
        taken.add(NbtUtils.createUUID(UUID.randomUUID()));
        data.put("Taken", taken);
        return data;
    }

    private static CompoundTag thing(String type, double x) {
        CompoundTag entity = new CompoundTag();
        entity.putString("id", type);
        entity.putUUID("UUID", UUID.randomUUID());
        CompoundTag thing = new CompoundTag();
        thing.put("Offset", doubles(x, 0, 0));
        thing.put("Entity", entity);
        return thing;
    }

    private static ListTag list(CompoundTag... tags) {
        ListTag list = new ListTag();
        list.addAll(List.of(tags));
        return list;
    }

    /** As PERSIST-01 laid the file down, with the same two craft. */
    private static CompoundTag formerSample(long clock) {
        CompoundTag data = new CompoundTag();
        data.putInt("Format", 1);
        data.putLong("Clock", clock);
        CompoundTag craft = new CompoundTag();
        craft.putUUID("Id", UUID.randomUUID());
        craft.putString("Representation", "spacemod:placeholder");
        craft.putString("Dimension", "spacemod:space");
        craft.put("Position", doubles(1.25, 64, -3));
        craft.put("Rotation", doubles(0, 0, 0, 1));
        craft.putDouble("Fuel", 150);
        CompoundTag entry = new CompoundTag();
        entry.putUUID("Player", UUID.randomUUID());
        entry.putInt("Seat", 2);
        ListTag aboard = new ListTag();
        aboard.add(entry);
        craft.put("Aboard", aboard);
        CompoundTag trajectory = new CompoundTag();
        trajectory.putInt("Version", 1);
        trajectory.putString("Model", "spacemod:kepler-coast");
        trajectory.putString("Body", "spacemod:earth");
        trajectory.putLong("Time", 100);
        double[] state = {7e6, 0, 0, 0, 7500, 0};
        String[] keys = {"X", "Y", "Z", "VX", "VY", "VZ"};
        for (int i = 0; i < 6; i++) {
            trajectory.putDouble(keys[i], state[i]);
        }
        trajectory.putBoolean("AccuracyLost", true);
        craft.put("Trajectory", trajectory);
        ListTag crafts = new ListTag();
        crafts.add(craft);
        CompoundTag parked = craft.copy();
        parked.putUUID("Id", UUID.randomUUID());
        parked.remove("Trajectory");
        parked.put("Aboard", new ListTag());
        crafts.add(parked);
        data.put("Craft", crafts);
        ListTag retired = new ListTag();
        retired.add(NbtUtils.createUUID(UUID.randomUUID()));
        data.put("Retired", retired);
        return data;
    }

    private static CompoundTag timed(long clock, long time) {
        CompoundTag data = sample(clock);
        trajectory(data).putLong("Time", time);
        return data;
    }

    private static void invalid(GameTestHelper helper, CompoundTag data, String what) {
        try {
            UniverseFile.read(data);
            helper.fail(what + " was accepted");
        } catch (UniverseFile.Invalid expected) {
            check(helper, !expected.laterFormat, what + " was taken for a later format");
        }
    }

    /** Loads a craft saved by an earlier build, orbiting with the anchor time {@code time}. */
    private static CraftRecord adopt(Scene s, long time) {
        CraftEntity made = CraftEntity.create(s.level, new CraftPose(new Vec(s.x, 64, s.z), Quat.ofYaw(0)));
        CompoundTag tag = new CompoundTag();
        check(s.helper, made.save(tag), "not saved");
        tag.put("CraftOrbit", orbitAt(time));
        CraftEntity old = load(s, tag);
        s.level.addLegacyChunkEntities(Stream.of(old));
        return universe(s).craft(old.craftId()).orElseThrow();
    }

    private static CompoundTag orbitAt(long time) {
        return OrbitTag.encode(new CoastingOrbit(new AstroState(BodyCatalog.EARTH, time,
                new StateVector(new Vector3(7e6, 0, 0), new Vector3(0, 7500, 0))), Bodies.CATALOG));
    }

    private static CompoundTag craft(CompoundTag data) {
        return data.getList("Craft", 10).getCompound(0);
    }

    private static CompoundTag parked(CompoundTag data) {
        return data.getList("Craft", 10).getCompound(1);
    }

    private static CompoundTag structure(CompoundTag data) {
        return data.getList("Structures", 10).getCompound(0);
    }

    private static CompoundTag block(CompoundTag data) {
        return structure(data).getList("Blocks", 10).getCompound(0);
    }

    private static CompoundTag player(CompoundTag data, int i) {
        return data.getList("Players", 10).getCompound(i);
    }

    private static CompoundTag left(CompoundTag data, int i) {
        return data.getList("Left", 10).getCompound(i);
    }

    private static CompoundTag thing(CompoundTag data) {
        return left(data, 0).getList("Things", 10).getCompound(0);
    }

    private static CompoundTag aboard(CompoundTag data) {
        return craft(data).getList("Aboard", 10).getCompound(0);
    }

    private static CompoundTag trajectory(CompoundTag data) {
        return craft(data).getCompound("Trajectory");
    }

    private static ListTag doubles(double... values) {
        ListTag list = new ListTag();
        for (double value : values) {
            list.add(DoubleTag.valueOf(value));
        }
        return list;
    }

    private PersistGameTests() {}
}
