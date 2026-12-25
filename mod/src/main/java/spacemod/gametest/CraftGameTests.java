package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.join;
import static spacemod.gametest.TestSupport.newProfile;
import static spacemod.gametest.TestSupport.remove;
import static spacemod.gametest.TestSupport.run;
import static spacemod.gametest.TestSupport.server;
import static spacemod.gametest.TestSupport.space;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.client.craft.RiderCulling;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.SeatRequest;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.universe.Universe;

/** Game tests for VEH-02; requirement numbers refer to its task spec. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CraftGameTests {
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void spawning(GameTestHelper helper) {
        Scene s = new Scene(helper, 1);
        s.start()
                .thenExecute(s.step(() -> {
                    // Without coordinates: at the source's position, nose along its yaw.
                    s.ok(s.operator().withPosition(s.at(0, 0, 0)).withRotation(new Vec2(20, 90)), "spawn");
                    s.ok(s.operator(), "spawn " + s.coords(0, 0, 40));
                    s.ok(s.operator(), "spawn " + s.coords(0, 0, 80) + " 180");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    List<CraftEntity> craft = s.craft();
                    check(helper, craft.size() == 3, "expected 3 craft, found " + craft.size());
                    Set<UUID> ids = new HashSet<>();
                    for (CraftEntity c : craft) {
                        check(helper, c.craftId().version() == 4, "craft ID is not version 4");
                        check(helper, !c.craftId().equals(c.getUUID()), "craft ID is the entity UUID");
                        ids.add(c.craftId());
                    }
                    check(helper, ids.size() == 3, "craft IDs are not distinct");
                    checkNose(helper, s.craftAt(0), new Vec(-1, 0, 0));
                    checkNose(helper, s.craftAt(40), new Vec(0, 0, 1));
                    checkNose(helper, s.craftAt(80), new Vec(0, 0, -1));
                    s.checkNoBlocks();

                    String listed = s.ok(s.operator(), "list");
                    for (CraftEntity c : craft) {
                        check(helper, listed.contains(c.shortId()), "list does not show " + c.shortId());
                    }

                    s.refused(s.operator().withLevel(server(helper).overworld()),
                            "spawn 0 100 0", "can only be spawned in spacemod:space");
                    check(helper, server(helper).overworld()
                            .getEntities(CraftEntities.CRAFT.get(), c -> true).isEmpty(), "craft in the overworld");

                    for (CraftEntity c : craft) {
                        s.ok(s.operator(), "remove " + c.craftId());
                    }
                    check(helper, s.craft().isEmpty(), "craft left after remove");
                    s.checkNoBlocks();
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void permissionAndArgumentRefusals(GameTestHelper helper) {
        Scene s = new Scene(helper, 2);
        String[] id = new String[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    id[0] = craft.craftId().toString();
                    String name = s.player.getScoreboardName();
                    CommandSourceStack low = s.operator().withPermission(1);
                    for (String command : new String[] {
                        "spawn", "spawn " + s.coords(0, 0, 20), "spawn " + s.coords(0, 0, 20) + " 90", "list",
                        "remove " + id[0], "seat " + name + " " + id[0] + " 0", "unseat " + name,
                        "move " + id[0] + " 1 0 0", "spin " + id[0] + " yaw 5", "spin " + id[0] + " pitch 5",
                        "spin " + id[0] + " roll 5", "stop " + id[0],
                    }) {
                        s.refused(low, command, "permission level 2");
                    }

                    String huge = "9".repeat(400);
                    CommandSourceStack op = s.operator().withPermission(2);
                    s.refused(op, "move " + id[0] + " 41 0 0", "at most 40");
                    s.refused(op, "move " + id[0] + " 30 30 0", "at most 40");
                    s.refused(op, "move " + id[0] + " 0 " + huge + " 0", "finite");
                    s.refused(op, "spin " + id[0] + " yaw 46", "-45 to 45");
                    s.refused(op, "spin " + id[0] + " roll -45.5", "-45 to 45");
                    s.refused(op, "spin " + id[0] + " pitch " + huge, "finite");
                    s.refused(op, "spawn " + s.coords(0, 0, 20) + " " + huge, "finite");
                    s.refused(op, "remove zzzz", "no craft has an ID");
                    s.refused(op, "stop zzzz", "no craft has an ID");
                    s.refused(op, "seat " + name + " " + id[0] + " 4", "no seat 4");
                    s.refused(op, "seat " + name + " " + id[0] + " -1", "no seat -1");
                    s.refused(op, "unseat " + name, "not seated");

                    check(helper, s.craft().size() == 1, "a refused command spawned or removed a craft");
                    check(helper, craft.motion().velocity().equals(Vec.ZERO)
                            && craft.motion().degreesPerSecond() == 0, "a refused command set the craft moving");
                    check(helper, !s.player.isPassenger(), "a refused command seated the player");

                    // The limits themselves are allowed.
                    s.ok(op, "move " + id[0] + " 0 0 0");
                    s.ok(op, "spin " + id[0] + " yaw -45");
                    s.ok(op, "stop " + id[0]);
                }))
                // Seventeen IDs have only sixteen first digits to choose from.
                .thenExecute(s.step(() -> {
                    for (int i = 0; i < 16; i++) {
                        s.ok(s.operator(), "spawn " + s.coords(0, 0, 0));
                    }
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    List<CraftEntity> craft = s.craft();
                    check(helper, craft.size() == 17, "expected 17 craft, found " + craft.size());
                    Set<Character> seen = new HashSet<>();
                    Character shared = null;
                    for (CraftEntity c : craft) {
                        if (!seen.add(c.craftId().toString().charAt(0))) {
                            shared = c.craftId().toString().charAt(0);
                        }
                    }
                    s.refused(s.operator(), "remove " + shared, "craft have an ID starting with");
                    check(helper, s.craft().size() == 17, "an ambiguous prefix removed a craft");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void sittingAndGettingUp(GameTestHelper helper) {
        Scene s = new Scene(helper, 3);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    s.standBy(s.player, craft, 0);
                    check(helper, craft.request(s.player, 0) == null, "could not sit in a free seat");
                    check(helper, s.player.getVehicle() == craft && craft.seatOf(s.player) == 0, "not in seat 0");
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkInSeat(helper, craft, s.player, 0);
                    s.player.setShiftKeyDown(true);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, !s.player.isPassenger(), "sneaking did not get the player up");
                    check(helper, craft.occupant(0) == null, "the seat was not freed");
                    checkInCabin(helper, craft, s.player, 0);
                    s.player.setShiftKeyDown(false);
                    // Again at once, then another seat, then the first again.
                    check(helper, craft.request(s.player, 0) == null, "could not sit again at once");
                    check(helper, craft.request(s.player, 2) == null, "could not change seats");
                    check(helper, craft.seatOf(s.player) == 2, "not in seat 2");
                    check(helper, craft.occupant(0) == null, "seat 0 was not freed by changing seats");
                    for (int i = 0; i < 5; i++) {
                        s.ok(s.operator(), "unseat " + s.player.getScoreboardName());
                        check(helper, !s.player.isPassenger(), "unseat did not unseat");
                        check(helper, craft.request(s.player, i % 4) == null, "could not sit again, time " + i);
                    }
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void gettingUpFromATurnedCraft(GameTestHelper helper) {
        Scene s = new Scene(helper, 4);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 70")))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    s.ok(s.operator(), "spin " + craft.craftId() + " roll 45");
                    check(helper, craft.board(s.player, 3) == null, "could not sit");
                }))
                .thenIdle(50)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkInSeat(helper, craft, s.player, 3);
                    s.ok(s.operator(), "stop " + craft.craftId());
                    s.player.setShiftKeyDown(true);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, !s.player.isPassenger(), "sneaking did not get the player up");
                    checkInCabin(helper, s.craftAt(0), s.player, 3);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    /** VEH-04: the rule the client applies each tick to keep riders from being culled. */
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void seatedRidersAreNotFrustumCulled(GameTestHelper helper) {
        Scene s = new Scene(helper, 31);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    List<Entity> entities = List.of(s.player, craft);
                    RiderCulling.update(entities);
                    check(helper, !s.player.noCulling, "a player on foot was exempted");
                    check(helper, craft.board(s.player, 0) == null, "could not sit");
                    RiderCulling.update(entities);
                    check(helper, s.player.noCulling, "a seated player can still be culled");
                    check(helper, !craft.noCulling, "the craft itself was exempted");
                    s.player.stopRiding();
                    RiderCulling.update(entities);
                    check(helper, !s.player.noCulling, "the exemption outlasted the ride");

                    s.player.noCulling = true;
                    RiderCulling.update(entities);
                    check(helper, s.player.noCulling, "cleared a flag that was set elsewhere");
                    s.player.noCulling = false;
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void theServerRefusesSeating(GameTestHelper helper) {
        Scene s = new Scene(helper, 5);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    ServerPlayer other = s.another();
                    s.standBy(s.player, craft, 1);
                    s.standBy(other, craft, 1);

                    // Two players, one seat.
                    check(helper, craft.request(s.player, 1) == null, "first player was not seated");
                    Vec3 before = other.position();
                    String refusal = craft.request(other, 1);
                    check(helper, refusal != null && refusal.contains("occupied"), "occupied seat: " + refusal);
                    check(helper, !other.isPassenger() && other.position().equals(before), "the loser was moved");
                    check(helper, s.player.getUUID().equals(craft.occupant(1)), "the winner lost the seat");
                    s.refused(s.operator(), "seat " + other.getScoreboardName() + " " + craft.craftId() + " 1",
                            "occupied");

                    // A player changing seats into a taken one stays where they were.
                    check(helper, craft.request(other, 2) == null, "second player was not seated in seat 2");
                    check(helper, craft.request(other, 1) != null, "took an occupied seat by changing seats");
                    check(helper, craft.seatOf(other) == 2, "a refused change of seats moved the player");
                    other.stopRiding();

                    check(helper, craft.request(other, 4) != null, "seat 4 exists");
                    check(helper, craft.request(other, -1) != null, "seat -1 exists");

                    Vec3 far = toVec3(craft.pose().toWorld(CraftDesign.eye(0).add(new Vec(0, 7.6, 0))));
                    other.setPos(far.x, far.y - other.getEyeHeight(), far.z);
                    refusal = craft.request(other, 0);
                    check(helper, refusal != null && refusal.contains("too far"), "from 7 blocks: " + refusal);
                    check(helper, !other.isPassenger(), "seated from too far away");
                    s.ok(s.operator(), "seat " + other.getScoreboardName() + " " + craft.craftId() + " 0");
                    check(helper, craft.seatOf(other) == 0, "the command did not seat from a distance");
                    other.stopRiding();

                    s.standBy(other, craft, 3);
                    other.setGameMode(GameType.SPECTATOR);
                    refusal = craft.request(other, 3);
                    check(helper, refusal != null && refusal.contains("spectator"), "spectator: " + refusal);
                    other.setGameMode(GameType.CREATIVE);

                    other.teleportTo(server(helper).overworld(), 0.5, 100, 0.5, 0, 0);
                    refusal = craft.request(other, 3);
                    check(helper, refusal != null && refusal.contains("dimension"), "other dimension: " + refusal);
                    s.refused(s.operator(), "seat " + other.getScoreboardName() + " " + craft.craftId() + " 3",
                            "dimension");
                    check(helper, craft.occupant(3) == null, "a refused request took seat 3");

                    // Only seats that the craft assigns, and only players.
                    other.teleportTo(s.level, s.x, 64, s.z, 0, 0);
                    check(helper, !other.startRiding(craft, true), "a player mounted without a seat");
                    Entity stand = EntityType.ARMOR_STAND.create(s.level);
                    check(helper, !stand.startRiding(craft, true), "an armour stand mounted a craft");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    /** The server's side of a right click: the packet's fields are whatever a client sent. */
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void seatRequestPacket(GameTestHelper helper) {
        Scene s = new Scene(helper, 14);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    s.standBy(s.player, craft, 0);
                    check(helper, !new SeatRequest(Integer.MAX_VALUE, 0).handle(s.player), "unknown entity");
                    check(helper, !new SeatRequest(s.player.getId(), 0).handle(s.player), "entity that is no craft");
                    check(helper, !new SeatRequest(craft.getId(), 99).handle(s.player), "seat 99");
                    check(helper, !s.player.isPassenger(), "a bad request seated the player");
                    check(helper, new SeatRequest(craft.getId(), 0).handle(s.player), "a good request was refused");
                    check(helper, craft.seatOf(s.player) == 0, "not in seat 0");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void movementAndSpin(GameTestHelper helper) {
        Scene s = new Scene(helper, 6);
        CraftPose[] seen = new CraftPose[1];
        int[] age = new int[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.board(s.player, 0) == null, "could not sit");
                    seen[0] = craft.pose();
                    age[0] = craft.tickCount;
                    s.ok(s.operator(), "move " + craft.craftId() + " 0 0 10");
                    check(helper, craft.pose().equals(seen[0]), "starting to move jumped the craft");
                }))
                .thenIdle(20)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craft().get(0);
                    int ticks = craft.tickCount - age[0];
                    check(helper, ticks > 5, "the craft is not ticking");
                    checkClose(helper, seen[0].position().add(new Vec(0, 0, 0.5 * ticks)), craft.pose().position(),
                            "position after " + ticks + " ticks at 10 m/s");
                    checkInSeat(helper, craft, s.player, 0);

                    seen[0] = craft.pose();
                    age[0] = craft.tickCount;
                    s.ok(s.operator(), "spin " + craft.craftId() + " yaw 30");
                    check(helper, craft.pose().equals(seen[0]), "starting to spin jumped the craft");
                }))
                .thenIdle(20)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craft().get(0);
                    int ticks = craft.tickCount - age[0];
                    checkClose(helper, seen[0].position().add(new Vec(0, 0, 0.5 * ticks)), craft.pose().position(),
                            "velocity did not keep running while spinning");
                    checkRotation(helper, Quat.ofYaw(1.5 * ticks), craft.pose().rotation(), "yaw after " + ticks);
                    checkInSeat(helper, craft, s.player, 0);

                    seen[0] = craft.pose();
                    age[0] = craft.tickCount;
                    s.ok(s.operator(), "move " + craft.craftId() + " 0 4 0");
                    check(helper, craft.pose().equals(seen[0]), "changing velocity jumped the craft");
                }))
                .thenIdle(20)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craft().get(0);
                    int ticks = craft.tickCount - age[0];
                    checkClose(helper, seen[0].position().add(new Vec(0, 0.2 * ticks, 0)), craft.pose().position(),
                            "position after changing velocity");
                    checkRotation(helper, seen[0].rotation().mul(Quat.ofYaw(1.5 * ticks)), craft.pose().rotation(),
                            "spin did not keep running through a change of velocity");
                    seen[0] = craft.pose();
                    s.ok(s.operator(), "stop " + craft.craftId());
                    check(helper, craft.pose().equals(seen[0]), "stopping jumped the craft");
                }))
                .thenIdle(20)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craft().get(0);
                    checkClose(helper, seen[0].position(), craft.pose().position(), "moved after stop");
                    checkRotation(helper, seen[0].rotation(), craft.pose().rotation(), "turned after stop");
                    checkInSeat(helper, craft, s.player, 0);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void logoutAsTheOnlyRider(GameTestHelper helper) {
        Scene s = new Scene(helper, 7);
        ServerPlayer[] rider = new ServerPlayer[1];
        GameProfile profile = newProfile();
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    rider[0] = s.join(profile);
                    rider[0].teleportTo(s.level, s.x, 64, s.z, 0, 0);
                    check(helper, craft.board(rider[0], 0) == null, "could not sit");
                    check(helper, !rider[0].saveWithoutId(new CompoundTag()).contains("RootVehicle"),
                            "the craft would be saved into its rider's player data");
                    UUID id = craft.craftId();
                    s.leave(rider[0]);
                    check(helper, !craft.isRemoved(), "the craft left with its rider");
                    check(helper, craft.occupant(0) == null, "the seat was not freed by logging out");
                    rider[0] = s.join(profile);
                    check(helper, s.craft().size() == 1 && s.craft().get(0).craftId().equals(id),
                            "logging in again changed the craft");
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    // PERSIST-01 R5: back in their seat.
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.seatOf(rider[0]) == 0, "not seated again after logging in");
                    // With someone else aboard, that rider is undisturbed.
                    rider[0].teleportTo(s.level, s.x, 64, s.z, 0, 0);
                    check(helper, craft.board(s.player, 1) == null, "could not seat the bystander");
                    check(helper, craft.board(rider[0], 2) == null, "could not seat the leaver");
                    s.leave(rider[0]);
                    check(helper, craft.seatOf(s.player) == 1 && s.player.getVehicle() == craft,
                            "the other rider was disturbed");
                    check(helper, craft.occupant(2) == null, "seat 2 was not freed");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void deathFreesTheSeat(GameTestHelper helper) {
        Scene s = new Scene(helper, 8);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    ServerPlayer victim = s.another();
                    check(helper, craft.board(victim, 0) == null, "could not sit");
                    check(helper, craft.board(s.player, 1) == null, "could not seat the bystander");
                    victim.setHealth(0);
                    victim.die(victim.damageSources().genericKill());
                    check(helper, !victim.isPassenger(), "a dead player is still seated");
                    check(helper, craft.occupant(0) == null, "the seat was not freed by death");
                    check(helper, craft.seatOf(s.player) == 1 && !craft.isRemoved(), "the other rider was disturbed");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void leavingTheDimensionFreesTheSeat(GameTestHelper helper) {
        Scene s = new Scene(helper, 9);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    ServerPlayer traveller = s.another();
                    check(helper, craft.board(traveller, 0) == null, "could not sit");
                    run(helper, s.operator().withSuppressedOutput(),
                            "spacemod space leave " + traveller.getScoreboardName());
                    check(helper, traveller.level() == server(helper).overworld(), "did not leave space");
                    check(helper, !traveller.isPassenger(), "still seated in the overworld");
                    check(helper, craft.occupant(0) == null, "the seat was not freed by leaving");
                    check(helper, !craft.isRemoved() && craft.level() == s.level, "the craft went with them");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void teleportingAwayFreesTheSeat(GameTestHelper helper) {
        Scene s = new Scene(helper, 10);
        Vec3 away = new Vec3(s.x + 25.5, 90, s.z + 0.5);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.board(s.player, 0) == null, "could not sit");
                    run(helper, s.operator().withSuppressedOutput(),
                            "tp " + s.player.getScoreboardName() + " " + away.x + " " + away.y + " " + away.z);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, !s.player.isPassenger(), "still seated after /tp");
                    check(helper, craft.occupant(0) == null, "the seat was not freed by /tp");
                    check(helper, s.player.position().distanceTo(away) < 0.1,
                            "the player is at " + s.player.position() + ", not " + away);
                    check(helper, craft.board(s.player, 0) == null, "could not sit again");
                    // /spreadplayers needs ground to land on; it announces itself with this event.
                    EventHooks.onEntityTeleportSpreadPlayersCommand(s.player, s.x + 200, 64, s.z);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, !s.player.isPassenger(), "still seated after a teleport event");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void removalUnseatsRiders(GameTestHelper helper) {
        Scene s = new Scene(helper, 11);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    ServerPlayer other = s.another();
                    check(helper, craft.board(s.player, 0) == null, "could not seat the first");
                    check(helper, craft.board(other, 3) == null, "could not seat the second");
                    float health = s.player.getHealth();
                    s.ok(s.operator(), "remove " + craft.craftId());
                    check(helper, craft.isRemoved() && s.craft().isEmpty(), "the craft is still there");
                    for (ServerPlayer player : List.of(s.player, other)) {
                        check(helper, !player.isPassenger(), "still seated in a removed craft");
                        check(helper, player.level() == s.level, "removal moved a rider out of the dimension");
                        check(helper, player.getHealth() == health, "removal harmed a rider");
                        check(helper, player.position().distanceTo(s.at(0, 0, 0)) < 8, "removal threw a rider away");
                    }
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void savingAndLoading(GameTestHelper helper) {
        Scene s = new Scene(helper, 12);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 33")))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.board(s.player, 0) == null, "could not sit");
                    s.ok(s.operator(), "move " + craft.craftId() + " 2 0 0");
                    s.ok(s.operator(), "spin " + craft.craftId() + " pitch 20");
                }))
                .thenIdle(30)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craft().get(0);
                    check(helper, !craft.save(new CompoundTag()), "a craft with a record was written to its chunk");
                    CompoundTag tag = TestSupport.entityData(craft);
                    check(helper, !tag.contains("Passengers") || tag.getList("Passengers", 10).isEmpty(),
                            "a rider was saved with the craft");
                    Entity loaded = EntityType.create(tag, s.level).orElseThrow();
                    CraftEntity again = (CraftEntity) loaded;
                    check(helper, again.craftId().equals(craft.craftId()), "the craft ID changed");
                    checkClose(helper, craft.pose().position(), again.pose().position(), "saved position");
                    checkRotation(helper, craft.pose().rotation(), again.pose().rotation(), "saved rotation");
                    check(helper, again.motion().velocity().equals(Vec.ZERO), "loaded with a velocity");
                    check(helper, again.motion().degreesPerSecond() == 0, "loaded with a spin");
                    for (int seat = 0; seat < 4; seat++) {
                        check(helper, again.occupant(seat) == null, "loaded with seat " + seat + " taken");
                    }
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    /** What a client that starts seeing the craft later is sent, ahead of any change. */
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void spawnDataCarriesIdAndRotation(GameTestHelper helper) {
        Scene s = new Scene(helper, 13);
        s.start()
                .thenExecute(s.step(() -> {
                    CraftEntity craft = CraftEntity.create(s.level,
                            new CraftPose(new Vec(s.x, 64, s.z), Quat.about(new Vec(0, 0, 1), 2)));
                    RegistryFriendlyByteBuf buffer =
                            new RegistryFriendlyByteBuf(Unpooled.buffer(), s.level.registryAccess());
                    craft.writeSpawnData(buffer);
                    CraftEntity received = CraftEntities.CRAFT.get().create(s.level);
                    received.readSpawnData(buffer);
                    check(helper, received.craftId().equals(craft.craftId()), "craft ID not in spawn data");
                    checkRotation(helper, craft.pose().rotation(), received.pose().rotation(), "rotation in spawn data");
                    buffer.release();
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // VEH-03 R2: frames are drawn anywhere between the two places of a tick.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void cullingBoxCoversBothEndsOfATick(GameTestHelper helper) {
        CraftEntity craft = CraftEntities.CRAFT.get().create(helper.getLevel());
        craft.setPos(100, 100, 100);
        craft.setOldPosAndRot();
        AABB before = craft.getBoundingBoxForCulling();
        craft.setPos(115, 100, 100);
        AABB box = craft.getBoundingBoxForCulling();
        // Deflated by the rounding of moving the corners.
        check(helper, contains(box, before.deflate(1e-6)), "the box " + box + " misses the old hull " + before);
        AABB after = before.move(15, 0, 0);
        check(helper, contains(box, after.deflate(1e-6)), "the box " + box + " misses the new hull " + after);
        helper.succeed();
    }

    private static boolean contains(AABB outer, AABB inner) {
        return outer.minmax(inner).equals(outer);
    }

    private static Vec3 toVec3(Vec v) {
        return new Vec3(v.x(), v.y(), v.z());
    }

    private static void checkNose(GameTestHelper helper, CraftEntity craft, Vec expected) {
        checkClose(helper, expected, craft.pose().rotation().apply(new Vec(0, 0, 1)), "nose direction");
    }

    private static void checkClose(GameTestHelper helper, Vec expected, Vec actual, String what) {
        check(helper, expected.sub(actual).length() < 1e-3, what + ": expected " + expected + ", got " + actual);
    }

    private static void checkRotation(GameTestHelper helper, Quat expected, Quat actual, String what) {
        check(helper, expected.angleTo(actual) < 1e-3, what + ": expected " + expected + ", got " + actual);
    }

    private static void checkInSeat(GameTestHelper helper, CraftEntity craft, ServerPlayer player, int seat) {
        check(helper, player.getVehicle() == craft && craft.seatOf(player) == seat, "not seated in seat " + seat);
        Vec3 eyes = player.getEyePosition();
        Vec expected = craft.pose().toWorld(CraftDesign.eye(seat));
        check(helper, eyes.distanceTo(toVec3(expected)) < 0.01,
                "eyes at " + eyes + ", seat " + seat + " eye point at " + expected);
    }

    private static void checkInCabin(GameTestHelper helper, CraftEntity craft, ServerPlayer player, int seat) {
        Vec body = craft.pose().toLocal(new Vec(player.getX(), player.getY() + 0.9, player.getZ()));
        check(helper, body.x() > 1 && body.x() < CraftDesign.WIDTH - 1
                && body.y() > 1 && body.y() < CraftDesign.HEIGHT - 1
                && body.z() > 1 && body.z() < CraftDesign.LENGTH - 1, "got up outside the cabin, at " + body);
        Vec middle = CraftDesign.SEATS.get(seat).add(new Vec(0.5, 0.5, 0.5));
        check(helper, body.sub(middle).length() < 4.5, "got up out of reach of the seat");
    }

    /**
     * One test's own patch of the space dimension, with a logged-in player in it to keep its chunks
     * ticking. Players and craft are removed when the test ends, whether a step failed or not.
     */
    static final class Scene {
        /** Keeps the test's chunks ticking without adding to the level's forced chunks. */
        private static final TicketType<ChunkPos> TICKET =
                TicketType.create("spacemod_craft_test", Comparator.comparingLong(ChunkPos::toLong));

        private static final int VIEW_DISTANCE = 5;

        final GameTestHelper helper;
        final ServerLevel level;
        final double x;
        final double z;
        /** For circular orbits, in km: the scene's own, as craft of other scenes nearby would share its region. */
        final int altitude;
        /** The craft first found at each offset. An orbiting one is no longer there. */
        private final Map<Double, UUID> found = new HashMap<>();
        final List<ServerPlayer> players = new ArrayList<>();
        ServerPlayer player;

        Scene(GameTestHelper helper, int number) {
            this.helper = helper;
            this.level = space(helper);
            // Inside the parking area, where a craft that is not orbiting belongs.
            this.x = 2048.0 * (number % 100) - 29_999.5;
            this.z = -8192.5 - 4096 * (number / 100);
            this.altitude = 400 + 10 * (number / 100) + number % 100;
        }

        /** The test server has no view distance, so that a player would load only the chunk they are in. */
        static void widenView(MinecraftServer server) {
            if (server.getPlayerList().getViewDistance() < VIEW_DISTANCE) {
                server.getPlayerList().setViewDistance(VIEW_DISTANCE);
                server.getPlayerList().setSimulationDistance(VIEW_DISTANCE);
            }
        }

        GameTestSequence start() {
            widenView(server(helper));
            player = another();
            chunks().forEach(chunk -> level.getChunkSource().addRegionTicket(TICKET, chunk, 2, chunk));
            // Chunks load off the server thread, so how many ticks that takes is not fixed.
            return helper.startSequence().thenWaitUntil(() -> {
                for (double dz : new double[] {-16, 0, 96}) {
                    check(helper, level.isPositionEntityTicking(BlockPos.containing(at(0, 0, dz))),
                            "chunks are not ticking entities yet");
                }
            });
        }

        /** Lets the test's chunks unload, by logging its players out and dropping its ticket. */
        void unload() {
            List.copyOf(players).forEach(this::leave);
            chunks().forEach(chunk -> level.getChunkSource().removeRegionTicket(TICKET, chunk, 2, chunk));
        }

        /** Loads them again, without a player. */
        void reload() {
            chunks().forEach(chunk -> level.getChunkSource().addRegionTicket(TICKET, chunk, 2, chunk));
        }

        private List<ChunkPos> chunks() {
            ChunkPos low = new ChunkPos(BlockPos.containing(at(-16, 0, -16)));
            ChunkPos high = new ChunkPos(BlockPos.containing(at(48, 0, 96)));
            return ChunkPos.rangeClosed(low, high).toList();
        }

        ServerPlayer join(GameProfile profile) {
            ServerPlayer joined = TestSupport.join(helper, profile);
            players.add(joined);
            return joined;
        }

        ServerPlayer another() {
            ServerPlayer joined = join(newProfile());
            joined.setGameMode(GameType.CREATIVE);
            joined.teleportTo(level, x, 64, z, 0, 0);
            return joined;
        }

        void leave(ServerPlayer leaver) {
            players.remove(leaver);
            remove(helper, leaver);
        }

        /** Puts a player's eyes two blocks above a seat. */
        void standBy(ServerPlayer who, CraftEntity craft, int seat) {
            Vec eye = craft.pose().toWorld(CraftDesign.eye(seat).add(new Vec(0, 1, 0)));
            who.setPos(eye.x(), eye.y() - who.getEyeHeight(), eye.z());
        }

        Vec3 at(double dx, double dy, double dz) {
            return new Vec3(x + dx, 64 + dy, z + dz);
        }

        /**
         * A place of the scene's own that nobody in it loads. Halfway to the next row, as every scene
         * counts all craft within 1000 blocks in x and z as its own and destroys them when it ends.
         */
        Vec3 elsewhere() {
            return new Vec3(x, 70, z - 2048);
        }

        String coords(double dx, double dy, double dz) {
            Vec3 p = at(dx, dy, dz);
            return p.x + " " + p.y + " " + p.z;
        }

        CommandSourceStack operator() {
            return server(helper).createCommandSourceStack().withLevel(level);
        }

        List<CraftEntity> craft() {
            List<CraftEntity> mine = new ArrayList<>();
            for (CraftEntity c : level.getEntities(CraftEntities.CRAFT.get(), c -> !c.isRemoved())) {
                if (Math.abs(c.getX() - x) < 1000 && Math.abs(c.getZ() - z) < 1000 || found.containsValue(c.craftId())) {
                    mine.add(c);
                }
            }
            return mine;
        }

        CraftEntity craftAt(double dz) {
            for (CraftEntity c : craft()) {
                if (Math.abs(c.getX() - x) < 1 && Math.abs(c.getZ() - (z + dz)) < 1) {
                    found.put(dz, c.craftId());
                    return c;
                }
            }
            for (CraftEntity c : craft()) {
                if (c.craftId().equals(found.get(dz))) {
                    return c;
                }
            }
            helper.fail("no craft at offset " + dz);
            return null;
        }

        void checkNoBlocks() {
            for (BlockPos pos : BlockPos.betweenClosed(
                    BlockPos.containing(at(-8, -8, -8)), BlockPos.containing(at(8, 8, 88)))) {
                check(helper, level.getBlockState(pos).isAir(), "block at " + pos);
            }
        }

        /** Runs one of the mod's commands that must succeed, and returns what it said. */
        String say(String command) {
            Said said = new Said();
            int result = run(helper, operator().withSource(said), "spacemod " + command);
            check(helper, result == 1, command + " was refused: " + said);
            return said.toString();
        }

        /** Runs a craft command that must succeed, and returns what it said. */
        String ok(CommandSourceStack source, String command) {
            Said said = new Said();
            int result = run(helper, source.withSource(said), "spacemod craft " + command);
            check(helper, result == 1, command + " was refused: " + said);
            return said.toString();
        }

        /** Runs a craft command that must be refused, saying {@code why}. */
        void refused(CommandSourceStack source, String command, String why) {
            Said said = new Said();
            int result = run(helper, source.withSource(said), "spacemod craft " + command);
            check(helper, result == 0, command + " was not refused");
            check(helper, said.toString().contains(why), command + " was refused with: " + said);
        }

        /** Wraps a step so that a failure in it still cleans up. */
        Runnable step(Runnable body) {
            return () -> {
                try {
                    body.run();
                } catch (Throwable failure) {
                    close();
                    throw failure;
                }
            };
        }

        void close() {
            Universe universe = Universe.of(server(helper));
            craft().forEach(craft -> {
                universe.destroy(craft.craftId());
                craft.discard();
            });
            found.values().forEach(universe::destroy);
            List.copyOf(players).forEach(this::leave);
            chunks().forEach(chunk -> level.getChunkSource().removeRegionTicket(TICKET, chunk, 2, chunk));
        }
    }

    private static final class Said implements CommandSource {
        private final StringBuilder text = new StringBuilder();

        @Override
        public void sendSystemMessage(Component message) {
            text.append(message.getString()).append('\n');
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }

        @Override
        public String toString() {
            return text.toString();
        }
    }

    private CraftGameTests() {}
}
