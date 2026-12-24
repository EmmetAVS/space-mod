package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.server;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.clock.ClockSync;
import spacemod.clock.WorldClock;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.OrbitTag;
import spacemod.craft.math.CraftMotion;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.motion.ExactPropagation;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.Cells;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.sky.CraftSky;
import spacemod.sky.DisplayClock;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/** Game tests for FLY-01: the state handed between core and game. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OrbitGameTests {
    // The catalog's Earth, written out so that the closed form is independent of it.
    private static final double MU = 3.98600435507e14;
    private static final double R = 6_771_008.8;
    private static final long DAY = 86_400_000_000L;

    private static long now(GameTestHelper helper) {
        return WorldClock.of(server(helper)).micros();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void orbitPlacedByCircular(GameTestHelper helper) {
        Scene s = new Scene(helper, 101);
        long[] t0 = new long[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    t0[0] = now(helper);
                    s.ok(s.operator(), "orbit " + craft.craftId() + " earth circular 400 30");
                    checkCircular(helper, craft, t0[0], t0[0]);
                    check(helper, craft.orbit().orElseThrow().anchor().t() == t0[0], "not placed at the clock's time");
                }))
                .thenIdle(60)
                .thenExecute(s.step(() -> {
                    long t1 = now(helper);
                    check(helper, t1 > t0[0], "the clock did not advance");
                    checkCircular(helper, s.craftAt(0), t0[0], t1);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static void checkCircular(GameTestHelper helper, CraftEntity craft, long t0, long t) {
        AstroState state = craft.astroState(t).orElseThrow();
        check(helper, state.body().equals("spacemod:earth") && state.t() == t, "wrong body or time");
        double w = Math.sqrt(MU / (R * R * R));
        double a = w * (t - t0) / 1e6;
        double cos = Math.cos(Math.toRadians(30));
        double sin = Math.sin(Math.toRadians(30));
        Vector3 r = new Vector3(R * Math.cos(a), R * Math.sin(a) * cos, R * Math.sin(a) * sin);
        Vector3 v = new Vector3(-R * w * Math.sin(a), R * w * Math.cos(a) * cos, R * w * Math.cos(a) * sin);
        check(helper, state.state().position().minus(r).norm() < 1, "position " + state);
        check(helper, state.state().velocity().minus(v).norm() < 0.001, "velocity " + state);
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void orbitPlacedByStateAndReplaced(GameTestHelper helper) {
        Scene s = new Scene(helper, 102);
        StateVector placed = new StateVector(new Vector3(1_900_000, 12_345, -6_789), new Vector3(3, 1600, 25));
        long[] t0 = new long[1];
        UUID[] id = new UUID[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    id[0] = craft.craftId();
                    t0[0] = now(helper);
                    s.ok(s.operator(), "orbit " + id[0] + " moon state 1900000 12345 -6789 3 1600 25");
                    check(helper, craft.astroState(t0[0]).orElseThrow()
                            .equals(new AstroState(BodyCatalog.MOON, t0[0], placed)), "not exactly the placed state");
                }))
                .thenIdle(40)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    long t1 = now(helper);
                    PropagationResult core = ExactPropagation.propagate(placed,
                            Bodies.CATALOG.body(BodyCatalog.MOON).mu(), t1 - t0[0]);
                    check(helper, craft.astroState(t1).orElseThrow().state()
                            .equals(((PropagationResult.Success) core).state()), "not core's propagation of the placed state");
                    s.ok(s.operator(), "orbit " + id[0] + " sun state 150000000000 0 0 0 29780 0");
                    check(helper, craft.orbit().orElseThrow().anchor().body().equals(BodyCatalog.SUN), "not replaced");
                    check(helper, craft.craftId().equals(id[0]), "replacing changed the craft ID");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // REGION-04 R3, for one craft: its region's origin is its own state.
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void aCraftIsWhereItsStateIsInItsRegion(GameTestHelper helper) {
        Scene s = new Scene(helper, 103);
        RegionManager regions = RegionManager.of(server(helper));
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.board(s.player, 0) == null, "could not sit");
                    check(helper, regions.regionOf(s.player) == null, "a region without an orbit");
                    s.ok(s.operator(), "orbit " + craft.craftId() + " earth circular " + s.altitude + " 30");
                }))
                .thenWaitUntil(() -> check(helper, regions.regionOf(s.player) != null, "in no region yet"))
                .thenIdle(3)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    Region region = regions.regionOf(s.player);
                    check(helper, !region.cell().equals(Cells.Cell.PARKING), "in the parking area");
                    long t = now(helper);
                    AstroState at = craft.astroState(t).orElseThrow();
                    Vector3 r = at.state().position();
                    Vector3 v = at.state().velocity();
                    RegionFrame frame = region.frame(t);
                    Vector3 centre = region.anchor();
                    check(helper, frame.toAstro(new NativeState(centre, Vector3.ZERO)).state().position().minus(r).norm()
                            < 1e-6, "the origin is not the craft's state");
                    check(helper, new Vector3(craft.getX(), craft.getY(), craft.getZ()).minus(centre).norm() < 1e-3,
                            "the craft is at " + craft.position() + ", not " + centre);
                    // East is +X, up is +Z and south is -Y.
                    checkMapped(helper, frame, centre, new Vector3(10, 0, 0), new Vector3(1, 0, 0), r, v,
                            new Vector3(10, 0, 0), new Vector3(1, 0, 0));
                    checkMapped(helper, frame, centre, new Vector3(0, 10, 0), new Vector3(0, 2, 0), r, v,
                            new Vector3(0, 0, 10), new Vector3(0, 0, 2));
                    checkMapped(helper, frame, centre, new Vector3(0, 0, 10), new Vector3(0, 0, 3), r, v,
                            new Vector3(0, -10, 0), new Vector3(0, -3, 0));
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static void checkMapped(GameTestHelper helper, RegionFrame region, Vector3 centre, Vector3 offset,
            Vector3 u, Vector3 r, Vector3 v, Vector3 expectedOffset, Vector3 expectedVelocity) {
        StateVector mapped = region.toAstro(new NativeState(centre.plus(offset), u)).state();
        check(helper, mapped.position().minus(r.plus(expectedOffset)).norm() < 1e-5, "position for " + offset);
        check(helper, mapped.velocity().minus(v.plus(expectedVelocity)).norm() < 1e-8, "velocity for " + u);
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void anOrbitChangesOnlyTheCraftsPlace(GameTestHelper helper) {
        Scene s = new Scene(helper, 104);
        Vec3[] before = new Vec3[1];
        CompoundTag[] orbit = new CompoundTag[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 33")))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.board(s.player, 0) == null, "could not sit");
                    s.ok(s.operator(), "spin " + craft.craftId() + " yaw 10");
                    s.ok(s.operator(), "move " + craft.craftId() + " 0 2 0");
                }))
                .thenIdle(10)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    before[0] = craft.position();
                    Vec nose = craft.pose().rotation().apply(new Vec(0, 0, 1));
                    s.ok(s.operator(), "orbit " + craft.craftId() + " earth circular " + s.altitude);
                    orbit[0] = craft.orbitTag();
                    check(helper, craft.position().equals(before[0]), "moved before its region was ready");
                    check(helper, craft.pose().rotation().apply(new Vec(0, 0, 1)).sub(nose).length() < 1e-9,
                            "placing turned the craft");
                    check(helper, craft.seatOf(s.player) == 0, "placing disturbed the rider");
                    CraftMotion motion = craft.motion();
                    check(helper, motion.velocity().equals(Vec.ZERO), "the debug velocity was not zeroed");
                    check(helper, motion.axis() == CraftMotion.Axis.YAW && motion.degreesPerSecond() == 10,
                            "placing stopped the spin");
                }))
                .thenWaitUntil(() -> check(helper,
                        RegionManager.of(server(helper)).regionOf(s.player) != null, "in no region yet"))
                .thenExecute(s.step(() -> before[0] = s.craftAt(0).position()))
                .thenIdle(40)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.position().distanceTo(before[0]) < 1e-3, "alone, it moved in its region");
                    check(helper, craft.seatOf(s.player) == 0 && s.player.getVehicle() == craft,
                            "the rider left while orbiting");
                    s.refused(s.operator(), "move " + craft.craftId() + " 5 0 0", "is orbiting");
                    check(helper, craft.motion().velocity().equals(Vec.ZERO), "a refused move set a velocity");
                    s.ok(s.operator(), "spin " + craft.craftId() + " pitch 20");
                    check(helper, craft.orbitTag().equals(orbit[0]), "spin changed the orbit");
                    s.ok(s.operator(), "stop " + craft.craftId());
                    check(helper, craft.orbitTag().equals(orbit[0]), "stop changed the orbit");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    // Its own batch: an orbit time this far back is before the test world's clock began, so the
    // universe file is invalid while the craft exists, and other tests read that file.
    @GameTest(template = "empty", batch = "orbitFromThePast", timeoutTicks = 20000)
    public static void savingAndReloadingAnOrbit(GameTestHelper helper) {
        Scene s = new Scene(helper, 105);
        CoastingOrbit[] original = new CoastingOrbit[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 33")))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    // Placed 65 days ago, so that the craft's own ticks have two hops to make.
                    AstroState placed = new AstroState(BodyCatalog.EARTH, now(helper) - 65 * DAY,
                            new StateVector(new Vector3(R, 0, 0), new Vector3(0, 6000, 4800)));
                    original[0] = new CoastingOrbit(placed, Bodies.CATALOG);
                    CraftEntity craft = s.craftAt(0);
                    RegionManager.of(server(helper)).placeInOrbit(
                            Universe.of(server(helper)).craft(craft.craftId()).orElseThrow(), placed);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    long anchor = craft.orbit().orElseThrow().anchor().t();
                    check(helper, anchor == original[0].anchor().t() + 2 * CoastingOrbit.HOP_MICROS,
                            "the anchor is not two hops on");
                    check(helper, OrbitTag.decode(craft.orbitTag()).anchor().t() == anchor, "a hop was not published");

                    check(helper, !craft.save(new CompoundTag()), "a craft with a record was written to its chunk");
                    CompoundTag tag = TestSupport.entityData(craft);
                    CraftEntity again = (CraftEntity) EntityType.create(tag, s.level).orElseThrow();
                    check(helper, again.craftId().equals(craft.craftId()), "the craft ID changed");
                    check(helper, again.position().equals(craft.position()), "the position changed");
                    check(helper, again.pose().rotation().apply(new Vec(0, 0, 1))
                            .sub(craft.pose().rotation().apply(new Vec(0, 0, 1))).length() < 1e-12, "the rotation changed");
                    for (long later : new long[] {now(helper), now(helper) + 1, now(helper) + 50 * DAY}) {
                        CoastingOrbit.At expected = (CoastingOrbit.At) original[0].stateAt(later);
                        check(helper, again.astroState(later).orElseThrow().equals(expected.state()),
                                "the reloaded state differs at " + later);
                        check(helper, craft.astroState(later).orElseThrow().equals(expected.state()),
                                "the hopped state differs at " + later);
                    }

                    tag.getCompound("CraftOrbit").putString("Body", "spacemod:nowhere");
                    CraftEntity unreadable = (CraftEntity) EntityType.create(tag, s.level).orElseThrow();
                    check(helper, unreadable.orbit().isEmpty(), "an unreadable orbit was loaded");
                    tag.remove("CraftOrbit");
                    CraftEntity old = (CraftEntity) EntityType.create(tag, s.level).orElseThrow();
                    check(helper, old.orbit().isEmpty(), "a craft saved without an orbit loaded orbiting");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void clientDataReproducesTheState(GameTestHelper helper) {
        Scene s = new Scene(helper, 106);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    s.ok(s.operator(), "orbit " + craft.craftId() + " moon circular 100 70");
                    CoastingOrbit received = OrbitTag.decode(overTheWire(s, craft.orbitTag()));
                    long live = now(helper);
                    for (long span : new long[] {0, 50_000, 3_600_000_000L, 40 * DAY}) {
                        long t = live + span;
                        check(helper, ((CoastingOrbit.At) received.stateAt(t)).state()
                                .equals(craft.astroState(t).orElseThrow()), "the client's state differs at " + t);
                    }
                    DisplayClock display = new DisplayClock();
                    display.tick(clockOverTheWire(live));
                    long drawn = display.at(0);
                    check(helper, drawn == live, "the first displayed time differs from the server's");
                    AstroState clientState = ((CoastingOrbit.At) received.stateAt(drawn)).state();
                    check(helper, CraftSky.scene(Bodies.CATALOG, craft.astroState(live).orElseThrow())
                            .equals(CraftSky.scene(new BodyCatalog(), clientState)),
                            "the client's scene (including map orientations) differs at " + drawn);
                    // It is in the data a client that starts tracking the craft later is sent.
                    boolean paired = craft.getEntityData().getNonDefaultValues().stream()
                            .anyMatch(value -> craft.orbitTag().equals(value.value()));
                    check(helper, paired, "the orbit is not sent to clients that start tracking later");
                    s.ok(s.operator(), "orbit " + craft.craftId() + " clear");
                    check(helper, OrbitTag.decode(overTheWire(s, craft.orbitTag())) == null, "clearing was not published");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static CompoundTag overTheWire(Scene s, CompoundTag tag) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), s.level.registryAccess());
        try {
            EntityDataSerializers.COMPOUND_TAG.codec().encode(buffer, tag);
            return EntityDataSerializers.COMPOUND_TAG.codec().decode(buffer);
        } finally {
            buffer.release();
        }
    }

    private static long clockOverTheWire(long t) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            ClockSync.CODEC.encode(buffer, new ClockSync(t));
            return ClockSync.CODEC.decode(buffer).micros();
        } finally {
            buffer.release();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void orbitCommandsAndRefusals(GameTestHelper helper) {
        Scene s = new Scene(helper, 107);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    String o = "orbit " + craft.craftId() + " ";
                    CommandSourceStack op = s.operator().withPermission(2);
                    String huge = "9".repeat(400);

                    s.refused(op, o + "clear", "is not orbiting");
                    s.refused(op, o + "info", "is not orbiting");
                    s.refused(op, o + "earth circular 90", "periapsis");
                    check(helper, craft.orbit().isEmpty(), "a refused placement placed the craft");
                    check(helper, !listedCraft(s, op, craft).contains("orbiting"), "list shows an orbit");

                    s.ok(op, o + "earth circular 400");
                    String info = s.ok(op, o + "info");
                    for (String part : new String[] {"orbits earth", "universe time", "position", "velocity",
                        "altitude 400.000 km", "periapsis 400.000 km", "apoapsis 400.000 km", "period 5544.9 s"}) {
                        check(helper, info.contains(part), "info lacks '" + part + "': " + info);
                    }
                    check(helper, listedCraft(s, op, craft).contains("orbiting earth"), "list does not show the orbit");
                    CompoundTag placed = craft.orbitTag();
                    check(helper, s.ok(op, o + "info").equals(info), "info changed something");

                    CommandSourceStack low = s.operator().withPermission(1);
                    for (String command : new String[] {"earth circular 500", "earth circular 500 10",
                        "moon state 1900000 0 0 0 1600 0", "sun circular 1000000", "clear", "info"}) {
                        s.refused(low, o + command, "permission level 2");
                    }

                    s.refused(op, "orbit zzzz earth circular 400", "no craft has an ID");
                    s.refused(op, o + "earth circular " + huge, "finite");
                    s.refused(op, o + "earth circular 400 " + huge, "finite");
                    s.refused(op, o + "earth circular 400 -1", "from 0 to 180");
                    s.refused(op, o + "earth circular 400 180.5", "from 0 to 180");
                    s.refused(op, o + "earth circular -7000", "periapsis");
                    s.refused(op, o + "earth circular 90", "periapsis");
                    s.refused(op, o + "earth circular 100.5", "periapsis");
                    s.refused(op, o + "moon circular 0.5", "periapsis");
                    s.refused(op, o + "earth circular 1100000000", "apoapsis");
                    s.refused(op, o + "sun state 100000000000 0 0 0 49500 0", "apoapsis");
                    s.refused(op, o + "earth state 7000000 0 0 0 11000 0", "not closed");
                    s.refused(op, o + "earth state 7000000 0 0 100 0 0", "periapsis");
                    // High where it is placed, with its periapsis at about 90 km.
                    s.refused(op, o + "earth state 30000000 0 0 0 " + apoapsisSpeed(6_461_008.8, 3e7) + " 0", "periapsis");
                    for (int i = 0; i < 6; i++) {
                        String[] numbers = {"7000000", "0", "0", "0", "7546", "0"};
                        numbers[i] = huge;
                        s.refused(op, o + "earth state " + String.join(" ", numbers), "finite");
                    }
                    check(helper, craft.orbitTag().equals(placed), "a refused command changed the orbit");

                    // The limits themselves are allowed.
                    s.ok(op, o + "earth circular 101 180");
                    s.ok(op, o + "moon circular 1");

                    s.ok(op, o + "clear");
                    check(helper, craft.orbit().isEmpty(), "clear left the orbit");
                    s.ok(op, "move " + craft.craftId() + " 5 0 0");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static String listedCraft(Scene s, CommandSourceStack op, CraftEntity craft) {
        // The list spans every loaded craft, including those in concurrently running tests.
        return s.ok(op, "list").lines()
                .filter(line -> line.startsWith(craft.shortId() + " in "))
                .findFirst()
                .orElseThrow(() -> new AssertionError("list is missing craft " + craft.shortId()));
    }

    private static String apoapsisSpeed(double periapsis, double apoapsis) {
        return Double.toString(Math.sqrt(MU * 2 * periapsis / (apoapsis * (periapsis + apoapsis))));
    }

    // Its own batch: an orbit time this far back is before the test world's clock began, so the
    // universe file is invalid while the craft exists, and other tests read that file.
    @GameTest(template = "empty", batch = "orbitFromThePast", timeoutTicks = 20000)
    public static void aStateCoreCannotComputeIsReported(GameTestHelper helper) {
        Scene s = new Scene(helper, 108);
        UUID[] id = new UUID[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    id[0] = craft.craftId();
                    check(helper, craft.board(s.player, 1) == null, "could not sit");
                    RegionManager.of(server(helper)).placeInOrbit(record(s, id[0]), new AstroState(BodyCatalog.EARTH,
                            now(helper) - 65 * DAY,
                            new StateVector(new Vector3(R, 0, 0), new Vector3(100, 0, 0))));
                }))
                .thenIdle(10)
                .thenExecute(s.step(() -> {
                    CraftRecord craft = record(s, id[0]);
                    check(helper, craft.orbit().stateAt(now(helper)) instanceof CoastingOrbit.Failed,
                            "expected an orbit with no state");
                    String info = s.ok(s.operator(), "orbit " + id[0] + " info");
                    check(helper, info.contains("cannot be computed: UNSUPPORTED_RADIAL"), "info says: " + info);
                    // REGION-04 R12.
                    String record = s.ok(s.operator(), "record " + id[0]);
                    check(helper, record.contains("loaded=false") && record.contains("position=none")
                            && record.contains("region=none") && record.contains("seat1=free"), record);
                    check(helper, s.player.isAlive() && !s.player.isPassenger()
                            && s.player.position().distanceTo(SpaceDimension.ENTRY) < 1e-6, "the rider was not saved");
                    s.ok(s.operator(), "orbit " + id[0] + " earth circular " + s.altitude);
                    check(helper, craft.orbit().stateAt(now(helper)) instanceof CoastingOrbit.At, "not placed again");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static CraftRecord record(Scene s, UUID id) {
        return Universe.of(server(s.helper)).craft(id).orElseThrow();
    }

    private OrbitGameTests() {}
}
