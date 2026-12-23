package region02.gametest;

import java.util.concurrent.locks.LockSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import region02.Region;
import region02.RegionManager;
import region02.Transfer;
import region02.restart.RestartCase;
import spacemod.SpaceMod;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;

/**
 * Identity and slot reuse (R2), what each transfer preserves measured from outside it (R4, R8), what
 * a distant transfer sends (R7), and vanilla teleports (R5).
 */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegionGameTests {
    private static CraftEntity craft(Run r, int column) {
        r.space.getChunk(column * 8 >> 4, 0);
        CraftEntity made = CraftEntity.create(r.space,
                new CraftPose(new Vec(column * 8 + 0.5, 128, 0.5), Quat.IDENTITY));
        r.check(r.space.addFreshEntity(made), "the craft was not added");
        return made;
    }

    private static AstroState circular(Run r, double altitude) {
        Body earth = Bodies.CATALOG.body(BodyCatalog.EARTH);
        return new AstroState(earth.id(), r.manager().now(), Placement.circular(earth, altitude, 0));
    }

    @GameTest(template = "empty", batch = "r2r01", timeoutTicks = 4000)
    public static void identityAndSlotReuse(GameTestHelper helper) {
        Run r = new Run(helper);
        List<Region> regions = new ArrayList<>();
        List<CraftEntity> craft = new ArrayList<>();
        craft.add(craft(r, 0));
        craft.add(craft(r, 1));
        regions.add(r.manager().orbit(craft.get(0), circular(r, 400_000)));
        regions.add(r.manager().orbit(craft.get(1), circular(r, 500_000)));
        r.check(!regions.get(0).id().equals(regions.get(1).id()) && regions.get(0).id().version() == 4,
                "regions need identities of their own");
        Vector3 first = regions.get(0).anchor();
        r.check(Math.abs(regions.get(1).anchor().x() - first.x()) >= 100_000
                || Math.abs(regions.get(1).anchor().z() - first.z()) >= 100_000, "slots are too near");
        helper.startSequence()
                .thenExecuteAfter(5, () -> craft.get(0).discard())
                .thenExecuteAfter(5, () -> {
                    r.check(!r.manager().registry().regions().containsKey(regions.get(0).id()), "not reclaimed");
                    CraftEntity again = craft(r, 2);
                    Region next = r.manager().orbit(again, circular(r, 600_000));
                    r.check(next.anchor().equals(first), "the free slot was not reused: " + next.anchor());
                    r.check(!next.id().equals(regions.get(0).id()), "a region ID was reused");
                    r.close();
                })
                .thenSucceed();
    }

    /** What is true of a floating player astronomically, from their region's frame. */
    private static AstroState floating(RegionManager manager, ServerPlayer player) {
        Region region = manager.regionAt(player.position()).orElseThrow();
        Vec3 v = player.getDeltaMovement().scale(20);
        return new RegionFrame(region.anchor(), region.originAt(manager.now()).orElseThrow())
                .toAstro(new NativeState(new Vector3(player.getX(), player.getY(), player.getZ()),
                        new Vector3(v.x, v.y, v.z)));
    }

    /**
     * One transfer with two seated players and one floating, set up as in the restart cases, and
     * measured from before the thresholds are released to after the last stage.
     */
    private static void preserves(GameTestHelper helper, String procedure, String kind) {
        Run r = new Run(helper);
        RestartCase set = RestartCase.build(r.manager(), procedure, kind);
        List<ServerPlayer> players = new ArrayList<>(List.of(r.join(), r.join(), r.join()));
        List<AstroState> before = new ArrayList<>();
        List<String> orbits = new ArrayList<>();
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    set.seat(r.manager(), players);
                    r.watch();
                })
                .thenExecuteFor(20, () -> {
                    r.clients();
                    r.sent(players.get(0));
                })
                .thenExecute(() -> {
                    before.add(floating(r.manager(), players.get(2)));
                    set.craft().forEach(c -> orbits.add(c.orbit().orElseThrow().anchor().toString()));
                    set.release(r.manager());
                })
                .thenExecuteFor(200, () -> {
                    r.clients();
                    r.checkInvariant();
                })
                .thenExecute(() -> {
                    RegionManager manager = r.manager();
                    List<Transfer.Result> done = manager.results();
                    r.check(done.stream().anyMatch(t -> t.kind().equals(kind.equals("hop") ? "merge" : kind)
                            && (kind.equals("split") || t.procedure().equals(procedure))),
                            "no " + procedure + " " + kind + ": " + done);
                    if (kind.equals("hop")) {
                        r.check(done.stream().anyMatch(t -> t.kind().equals("hop")), "the merge was not staged");
                    }
                    for (Transfer.Result t : done) {
                        r.check(t.statesIdentical() && t.seatsSame() && t.exclusive() && t.floatingDr() <= 0.01
                                && t.floatingDv() <= 0.01 && t.mappingError() <= 0.001, "not preserved: " + t);
                    }
                    for (int i = 0; i < 2; i++) {
                        CraftEntity c = set.craft().get(i);
                        r.check(c.orbit().orElseThrow().anchor().toString().equals(orbits.get(i)),
                                "a transfer changed a craft's orbit");
                        r.check(players.get(i).getVehicle() == c && c.seatOf(players.get(i)) == 0, "a seat changed");
                    }
                    AstroState left = ((CoastingOrbit.At) new CoastingOrbit(before.get(0), Bodies.CATALOG)
                            .stateAt(manager.now())).state();
                    AstroState now = floating(manager, players.get(2));
                    double dr = now.state().position().minus(left.state().position()).norm();
                    double dv = now.state().velocity().minus(left.state().velocity()).norm();
                    System.out.println("REGION-02 floating " + procedure + " " + kind + ": " + dr + " m, " + dv
                            + " m/s after " + done.size() + " transfers");
                    // The player here does not move as a client would: what their new velocity covers in the
                    // time since the transfer is allowed for.
                    double seconds = 10;
                    r.check(dv <= 0.01, "the floating player's velocity is " + dv + " m/s out");
                    r.check(dr <= 0.01 + seconds * players.get(2).getDeltaMovement().length() * 20,
                            "the floating player is " + dr + " m out");
                    r.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "r2r02", timeoutTicks = 4000)
    public static void distantMergePreserves(GameTestHelper helper) {
        preserves(helper, "distant", "merge");
    }

    @GameTest(template = "empty", batch = "r2r03", timeoutTicks = 4000)
    public static void distantSplitPreserves(GameTestHelper helper) {
        preserves(helper, "distant", "split");
    }

    @GameTest(template = "empty", batch = "r2r04", timeoutTicks = 4000)
    public static void nearMergePreserves(GameTestHelper helper) {
        preserves(helper, "near", "merge");
    }

    @GameTest(template = "empty", batch = "r2r05", timeoutTicks = 4000)
    public static void nearSplitPreserves(GameTestHelper helper) {
        preserves(helper, "near", "split");
    }

    @GameTest(template = "empty", batch = "r2r06", timeoutTicks = 4000)
    public static void stagedMergePreserves(GameTestHelper helper) {
        preserves(helper, "near", "hop");
    }

    private static boolean forgets(List<Object> sent, int id) {
        return sent.stream().anyMatch(m -> m instanceof ClientboundRemoveEntitiesPacket packet
                && packet.getEntityIds().contains(id));
    }

    /** With the mitigation no player is told to forget a craft that moves with them; without, they are. */
    private static void removals(GameTestHelper helper, boolean mitigation) {
        Run r = new Run(helper);
        r.manager().mitigation(mitigation);
        RestartCase set = RestartCase.build(r.manager(), "distant", "merge");
        List<ServerPlayer> players = List.of(r.join(), r.join());
        List<Integer> removed = new ArrayList<>();
        helper.startSequence()
                .thenExecuteAfter(5, () -> set.seat(r.manager(), players))
                .thenExecuteFor(40, () -> {
                    r.clients();
                    players.forEach(r::sent);
                })
                // Riding along with nothing happening: no removal, whatever else is loaded.
                .thenExecuteFor(20, () -> {
                    r.clients();
                    for (ServerPlayer player : players) {
                        r.check(!forgets(r.sent(player), player.getVehicle().getId()),
                                "a rider was told to forget their craft with no transfer under way");
                    }
                })
                .thenExecute(() -> set.release(r.manager()))
                .thenExecuteFor(40, () -> {
                    r.clients();
                    for (ServerPlayer player : players) {
                        if (forgets(r.sent(player), player.getVehicle().getId())) {
                            removed.add(player.getVehicle().getId());
                        }
                    }
                })
                .thenExecute(() -> {
                    r.check(r.manager().results().stream().anyMatch(t -> t.kind().equals("merge")), "no merge");
                    System.out.println("REGION-02 own craft removals, mitigation " + mitigation + ": " + removed);
                    r.check(mitigation == removed.isEmpty(), "own craft removals: " + removed);
                    r.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "r2r07", timeoutTicks = 4000)
    public static void mitigatedTransferRemovesNothing(GameTestHelper helper) {
        removals(helper, true);
    }

    @GameTest(template = "empty", batch = "r2r08", timeoutTicks = 4000)
    public static void unmitigatedTransferRemovesTheCraft(GameTestHelper helper) {
        removals(helper, false);
    }

    /**
     * A recentring is a jump of up to 128 blocks, into chunks a client may not have yet: no rider is told
     * to forget their craft, or the other one while it is near enough to be seen. Paced at a real
     * server's tick rate: this one runs ticks as fast as it can, far faster than chunks load.
     */
    @GameTest(template = "empty", batch = "r2r11", timeoutTicks = 4000)
    public static void recentringRemovesNothing(GameTestHelper helper) {
        Run r = new Run(helper);
        RestartCase set = RestartCase.build(r.manager(), "distant", "merge");
        List<ServerPlayer> players = List.of(r.join(), r.join());
        List<String> removed = new ArrayList<>();
        int[] ticks = {0};
        Runnable tick = () -> {
            LockSupport.parkNanos(50_000_000);
            r.clients();
        };
        helper.startSequence()
                .thenExecuteAfter(5, () -> set.seat(r.manager(), players))
                // Long enough for both players' surroundings to load and reach them.
                .thenExecuteFor(100, () -> {
                    tick.run();
                    players.forEach(r::sent);
                })
                // The merge leaves the craft far to one side of the anchor, so a recentring follows at once.
                .thenExecute(() -> set.release(r.manager()))
                .thenExecuteFor(300, () -> {
                    // Then more of them: a recentring takes up the craft's velocity, so each needs a kick.
                    // 60 ticks apart: 32 to pass the recentring limit, up to 20 more until it is looked at.
                    if (ticks[0] >= 60 && ticks[0] % 60 == 0) {
                        double speed = ticks[0] % 120 == 60 ? 40 : -40;
                        players.forEach(player -> r.manager().kick((CraftEntity) player.getVehicle(),
                                new Vector3(speed, 0, 0)));
                    }
                    ticks[0]++;
                    tick.run();
                    for (ServerPlayer player : players) {
                        List<Object> sent = r.sent(player);
                        for (ServerPlayer rider : players) {
                            boolean near = rider.position().distanceTo(player.position()) < 150;
                            if (near && forgets(sent, rider.getVehicle().getId())) {
                                removed.add((rider == player ? "own" : "other") + " at " + r.server.getTickCount() + "/" + ticks[0]);
                            }
                        }
                    }
                })
                .thenExecute(() -> {
                    long recentres = r.manager().results().stream().filter(t -> t.kind().equals("recentre")).count();
                    System.out.println("REGION-02 recentrings " + recentres + ", removals " + removed);
                    r.check(recentres >= 3, "only " + recentres + " recentrings");
                    r.check(removed.isEmpty(), "craft removed at a recentring: " + removed);
                    r.close();
                })
                .thenSucceed();
    }

    /**
     * As {@link #recentringRemovesNothing}, for a player who floats beside one craft and watches: through
     * a recentring they are told to forget neither craft nor either rider that is near enough to be seen.
     * (Found in a recording: a seated player was removed from a floating player's world and added again
     * within 0.01 s at a recentring.)
     */
    @GameTest(template = "empty", batch = "r2r13", timeoutTicks = 4000)
    public static void recentringRemovesNothingFromAFloatingPlayer(GameTestHelper helper) {
        Run r = new Run(helper);
        RestartCase set = RestartCase.build(r.manager(), "distant", "merge");
        List<ServerPlayer> players = List.of(r.join(), r.join(), r.join());
        List<String> removed = new ArrayList<>();
        int[] ticks = {0};
        Runnable tick = () -> {
            LockSupport.parkNanos(50_000_000);
            r.clients();
        };
        helper.startSequence()
                .thenExecuteAfter(5, () -> set.seat(r.manager(), players))
                .thenExecuteFor(100, () -> {
                    tick.run();
                    players.forEach(r::sent);
                })
                .thenExecute(() -> set.release(r.manager()))
                .thenExecuteFor(300, () -> {
                    if (ticks[0] >= 60 && ticks[0] % 60 == 0) {
                        double speed = ticks[0] % 120 == 60 ? 40 : -40;
                        players.subList(0, 2).forEach(player -> r.manager().kick((CraftEntity) player.getVehicle(),
                                new Vector3(speed, 0, 0)));
                    }
                    ticks[0]++;
                    tick.run();
                    ServerPlayer floater = players.get(2);
                    List<Object> sent = r.sent(floater);
                    players.forEach(r::sent);
                    for (ServerPlayer rider : players.subList(0, 2)) {
                        if (rider.position().distanceTo(floater.position()) < 140
                                && (forgets(sent, rider.getVehicle().getId()) || forgets(sent, rider.getId()))) {
                            removed.add("rider " + rider.getGameProfile().getName() + " at " + ticks[0]);
                        }
                    }
                })
                .thenExecute(() -> {
                    long recentres = r.manager().results().stream().filter(t -> t.kind().equals("recentre")).count();
                    System.out.println("REGION-02 floater: recentrings " + recentres + ", removals " + removed);
                    r.check(recentres >= 3, "only " + recentres + " recentrings");
                    r.check(removed.isEmpty(), "removed from a floating player at a recentring: " + removed);
                    r.close();
                })
                .thenSucceed();
    }

    /**
     * A floating player who is farther out than a rider, on the side the recentring moves the rider away
     * from, is still told about the rider through it. (Found in a recording: the rider was removed from
     * the floating player's world and added again within 0.01 s, because the transfer moved the rider and
     * let the tracker look at the floating player's view of them before that view had been brought up to
     * date.) The floating player here keeps 120 blocks ahead of the craft as it drifts out, so the recentring
     * that brings the craft back puts it at 120 + 64 blocks or more from where the player's view still is.
     */
    @GameTest(template = "empty", batch = "r2r14", timeoutTicks = 4000)
    public static void recentringKeepsAFloatingPlayersViewOfARider(GameTestHelper helper) {
        Run r = new Run(helper);
        RestartCase set = RestartCase.build(r.manager(), "distant", "merge");
        List<ServerPlayer> players = List.of(r.join(), r.join(), r.join());
        List<String> removed = new ArrayList<>();
        int[] ticks = {0};
        Runnable tick = () -> {
            LockSupport.parkNanos(50_000_000);
            r.clients();
        };
        helper.startSequence()
                .thenExecuteAfter(5, () -> set.seat(r.manager(), players))
                .thenExecuteFor(100, () -> {
                    tick.run();
                    players.forEach(r::sent);
                })
                .thenExecute(() -> {
                    set.release(r.manager());
                    r.manager().kick((CraftEntity) players.get(1).getVehicle(), new Vector3(20, 0, 0));
                })
                .thenExecuteFor(400, () -> {
                    ticks[0]++;
                    tick.run();
                    ServerPlayer rider = players.get(1);
                    ServerPlayer floater = players.get(2);
                    List<Object> sent = r.sent(floater);
                    players.forEach(r::sent);
                    if (rider.position().distanceTo(floater.position()) < 140
                            && (forgets(sent, rider.getVehicle().getId()) || forgets(sent, rider.getId()))) {
                        removed.add("rider at " + ticks[0]);
                    }
                    floater.setPos(rider.getX() + 120, rider.getY(), rider.getZ());
                    ((net.minecraft.server.level.ServerLevel) floater.level()).getChunkSource().move(floater);
                })
                .thenExecute(() -> {
                    long recentres = r.manager().results().stream().filter(t -> t.kind().equals("recentre")
                            && t.floating() > 0 && t.riders() > 0).count();
                    System.out.println("REGION-02 floater ahead: recentrings " + recentres + ", removals " + removed);
                    r.check(recentres >= 1, "no recentring moved the rider and the floating player");
                    r.check(removed.isEmpty(), "the rider was removed from a floating player's world: " + removed);
                    r.close();
                })
                .thenSucceed();
    }

    /**
     * A staged near merge moves one region towards the other in jumps of up to 128 blocks, 2 s apart, and
     * the craft of the player who does not move is in view of the other the whole time: nobody is told
     * to forget a craft that stays within view before and after a jump, whether it is their own or the
     * other's. (Found in the recordings: in every session the player who stayed lost sight of the other
     * craft for 0.5 s at the last jump.) Paced like a real server, as above.
     */
    @GameTest(template = "empty", batch = "r2r12", timeoutTicks = 4000)
    public static void stagedMergeRemovesNothing(GameTestHelper helper) {
        Run r = new Run(helper);
        RestartCase set = RestartCase.build(r.manager(), "near", "hop", 370);
        List<ServerPlayer> players = List.of(r.join(), r.join());
        List<String> removed = new ArrayList<>();
        Runnable tick = () -> {
            LockSupport.parkNanos(50_000_000);
            r.clients();
        };
        helper.startSequence()
                .thenExecuteAfter(5, () -> set.seat(r.manager(), players))
                .thenExecuteFor(100, () -> {
                    tick.run();
                    players.forEach(r::sent);
                })
                .thenExecute(() -> set.release(r.manager()))
                .thenExecuteFor(240, () -> {
                    tick.run();
                    for (ServerPlayer player : players) {
                        List<Object> sent = r.sent(player);
                        for (ServerPlayer rider : players) {
                            boolean near = rider.position().distanceTo(player.position()) < 140;
                            if (near && forgets(sent, rider.getVehicle().getId())) {
                                removed.add((rider == player ? "own" : "other") + " at " + r.server.getTickCount());
                            }
                        }
                    }
                })
                .thenExecute(() -> {
                    List<String> jumps = r.manager().results().stream()
                            .filter(t -> t.kind().equals("hop") || t.kind().equals("merge"))
                            .map(t -> t.kind() + "/" + Math.round(t.shift())).toList();
                    System.out.println("REGION-02 staged merge: " + jumps + ", removals " + removed);
                    r.check(jumps.size() >= 3, "only " + jumps);
                    r.check(removed.isEmpty(), "craft removed during a staged merge: " + removed);
                    r.close();
                })
                .thenSucceed();
    }

    private static void command(Run r, String text) {
        r.server.getCommands().performPrefixedCommand(r.server.createCommandSourceStack().withSuppressedOutput(),
                text);
    }

    private static String tp(UUID who, Vec3 to) {
        return "execute in spacemod:space run tp " + who + " " + to.x + " " + to.y + " " + to.z;
    }

    /** What vanilla /tp does to a member craft, a seated player and a floating one (R5). */
    @GameTest(template = "empty", batch = "r2r09", timeoutTicks = 4000)
    public static void vanillaTeleports(GameTestHelper helper) {
        Run r = new Run(helper);
        RestartCase set = RestartCase.build(r.manager(), "distant", "merge");
        List<ServerPlayer> players = List.of(r.join(), r.join(), r.join());
        CraftEntity first = set.craft().get(0);
        CraftEntity second = set.craft().get(1);
        RegionManager manager = r.manager();
        Region home = manager.regionOf(first.craftId()).orElseThrow();
        Region other = manager.regionOf(second.craftId()).orElseThrow();
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    set.seat(manager, players);
                    r.watch();
                })
                .thenExecuteAfter(10, () -> command(r, tp(first.getUUID(), new Vec3(5, 100, 5))))
                .thenExecuteFor(5, r::clients)
                .thenExecute(() -> {
                    // A member put somewhere else is back in its place by the next tick.
                    r.checkInvariant();
                    r.check(players.get(0).getVehicle() == first, "teleporting the craft unseated its rider");
                    System.out.println("REGION-02 tp craft: back in place, rider kept");
                    command(r, tp(players.get(0).getUUID(), new Vec3(5, 100, 5)));
                })
                .thenExecuteAfter(3, () -> {
                    ServerPlayer player = players.get(0);
                    r.check(player.getVehicle() == null, "vanilla /tp no longer unseats");
                    r.check(!manager.registry().seats().containsKey(player.getUUID()), "a seat record was left");
                    r.check(manager.regionAt(player.position()).isEmpty(), "far from every region, yet in one");
                    System.out.println("REGION-02 tp seated player far: unseated, in no region, record dropped");
                    // Into the other region, beside its craft.
                    command(r, tp(players.get(2).getUUID(), second.position().add(3, 2, 0)));
                })
                .thenExecuteAfter(3, () -> {
                    r.check(manager.regionAt(players.get(2).position()).orElseThrow().id().equals(other.id()),
                            "a floating player teleported beside a craft is not in its region");
                    command(r, tp(players.get(2).getUUID(), first.position().add(3, 2, 0)));
                })
                .thenExecuteAfter(3, () -> {
                    r.check(manager.regionAt(players.get(2).position()).orElseThrow().id().equals(home.id()),
                            "a floating player teleported back is not in that region");
                    System.out.println("REGION-02 tp floating player: belongs to the region they are put in");
                    r.close();
                })
                .thenSucceed();
    }

    /** A floating player flying from one region's area into its neighbour's changes region with it. */
    @GameTest(template = "empty", batch = "r2r10", timeoutTicks = 4000)
    public static void floatingBetweenNearRegions(GameTestHelper helper) {
        Run r = new Run(helper);
        RestartCase set = RestartCase.build(r.manager(), "near", "split");
        List<ServerPlayer> players = List.of(r.join(), r.join(), r.join());
        CraftEntity first = set.craft().get(0);
        CraftEntity second = set.craft().get(1);
        RegionManager manager = r.manager();
        List<UUID> visited = new ArrayList<>();
        int steps = 200;
        Vec3[] ends = new Vec3[2];
        int[] step = {0};
        helper.startSequence()
                .thenExecuteAfter(5, () -> set.seat(manager, players))
                .thenExecuteAfter(10, () -> set.release(manager))
                .thenExecuteAfter(10, () -> {
                    r.check(!manager.regionOf(first.craftId()).equals(manager.regionOf(second.craftId())),
                            "no split");
                    ends[0] = second.position().add(0, 2, 3);
                    ends[1] = first.position().add(0, 2, 3);
                    r.watch();
                })
                .thenExecuteFor(steps + 1, () -> {
                    ServerPlayer player = players.get(2);
                    Vec3 at = ends[0].lerp(ends[1], Math.min(1.0, step[0]++ / (double) steps));
                    player.connection.teleport(at.x, at.y, at.z, player.getYRot(), player.getXRot());
                    manager.regionAt(player.position()).map(Region::id)
                            .filter(id -> visited.isEmpty() || !visited.get(visited.size() - 1).equals(id))
                            .ifPresent(visited::add);
                    r.clients();
                })
                .thenExecute(() -> {
                    r.checkInvariant();
                    System.out.println("REGION-02 floating between near regions " + ends[0].distanceTo(ends[1])
                            + " m apart: " + visited.size() + " memberships, " + visited);
                    r.check(visited.equals(List.of(manager.regionOf(second.craftId()).orElseThrow().id(),
                            manager.regionOf(first.craftId()).orElseThrow().id())), "membership went " + visited);
                    r.close();
                })
                .thenSucceed();
    }
}
