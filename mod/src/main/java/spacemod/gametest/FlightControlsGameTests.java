package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.clock.WorldClock;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.CraftPresence;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.OrbitTag;
import spacemod.craft.PilotInput;
import spacemod.craft.math.CraftMotion;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.instruments.NavigationReadout;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/** CTRL-01 development tests through the production craft and input paths. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FlightControlsGameTests {
    private static final long TICK = 50_000;

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void flightPilotTurnsAndPowersBothRiders(GameTestHelper helper) {
        Scene s = new Scene(helper, 301);
        ServerPlayer[] passenger = new ServerPlayer[1];
        CraftPose[] startPose = new CraftPose[1];
        FlightState[] expected = new FlightState[1];
        double diagonal = 1 / Math.sqrt(2);
        Vec axis = new Vec(diagonal, diagonal, 0);
        int turn = PilotInput.PITCH_DOWN | PilotInput.YAW_LEFT;
        s.start()
                .thenExecute(s.step(() -> {
                    s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 180");
                    s.ok(s.operator(), "spawn " + s.coords(0, 0, 96));
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> place(s, s.craftAt(0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    passenger[0] = s.another();
                    PilotInput attempt = new PilotInput(craft.getId(), turn, 1, true);
                    check(helper, !attempt.handle(passenger[0]), "nearby player flew the craft");
                    check(helper, craft.board(passenger[0], 1) == null, "could not seat the passenger");
                    check(helper, !attempt.handle(passenger[0]), "passenger flew the craft");
                    CraftEntity other = s.craftAt(96);
                    // Before it is put in orbit: the players may have gone with the first craft by now.
                    check(helper, other.board(s.player, 0) == null, "could not seat pilot in other craft");
                    place(s, other);
                    check(helper, !attempt.handle(s.player), "pilot of another craft flew this craft");
                    check(helper, craft.board(s.player, 0) == null, "could not seat the pilot");
                    check(helper, !new PilotInput(craft.getId(), 64, 1, true).handle(s.player), "unknown steering bit");
                    check(helper, !new PilotInput(craft.getId(), 0, 2, true).handle(s.player), "illegal throttle step");

                    craft.setSpin(CraftMotion.Axis.ROLL, -30);
                    startPose[0] = craft.pose();
                    AstroState start = craft.astroState(now(helper)).orElseThrow();
                    expected[0] = coreStep(start, 200, 0.25, startPose[0].rotation(), axis.scale(Math.PI / 4));
                    check(helper, attempt.handle(s.player), "pilot input refused");
                    input(s, craft, turn, 0, false); // Two messages, one advancing interval.
                }))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkEndpoint(helper, craft, expected[0]);
                    Quat turned = startPose[0].rotation().mul(Quat.about(axis, Math.PI / 80));
                    check(helper, craft.pose().rotation().angleTo(turned) < 1e-12, "wrong combined turn");
                    check(helper, craft.motion().degreesPerSecond() == 0, "pilot turn did not cancel the debug spin");
                    FlightTelemetry flight = craft.flightTelemetry().orElseThrow();
                    check(helper, flight.appliedSteering().sub(axis.scale(Math.PI / 4)).length() < 1e-12,
                            "wrong applied steering reading");
                    checkSeat(helper, craft, s.player, 0);
                    checkSeat(helper, craft, passenger[0], 1);
                    // Opposing commands are neutral; cut without losing the seated pilot.
                    input(s, craft, PilotInput.ROLL_LEFT | PilotInput.ROLL_RIGHT, 0, true);
                    startPose[0] = craft.pose();
                }))
                .thenExecuteAfter(3, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkEndpoint(helper, craft, expected[0]);
                    check(helper, craft.pose().rotation().equals(startPose[0].rotation()), "craft turned after release");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void flightRaisesAndLowersOrbitThenCoasts(GameTestHelper helper) {
        Scene s = new Scene(helper, 302);
        CraftEntity[] retro = new CraftEntity[1];
        ServerPlayer[] retroPilot = new ServerPlayer[1];
        FlightState[] expected = new FlightState[2];
        CoastingOrbit[] controls = new CoastingOrbit[2];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0) + " 180")))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    place(s, s.craftAt(0));
                    CraftEntity template = CraftEntity.create(s.level,
                            new CraftPose(new Vec(s.x, 64, s.z + 96), Quat.IDENTITY));
                    CompoundTag low = save(helper, template);
                    low.putDouble("CraftFuel", 0.1);
                    retro[0] = load(low, s.level);
                    check(helper, s.level.addFreshEntity(retro[0]), "could not spawn low-fuel craft");
                    place(s, s.craftAt(96));
                    retroPilot[0] = s.another();
                }))
                .thenIdle(3)
                // The player goes with one of the two, and the other is made again beside it.
                .thenWaitUntil(() -> check(helper, s.craft().size() == 2, "not both there yet"))
                .thenExecute(s.step(() -> {
                    retro[0] = s.craftAt(96);
                    CraftEntity prograde = s.craftAt(0);
                    check(helper, prograde.board(s.player, 0) == null, "could not board prograde craft");
                    check(helper, retro[0].board(retroPilot[0], 0) == null, "could not board retrograde craft");
                    CraftEntity[] craft = {prograde, retro[0]};
                    ServerPlayer[] pilots = {s.player, retroPilot[0]};
                    // A neutral pilot does not override debug spin. The thrust follows that spin.
                    prograde.setSpin(CraftMotion.Axis.PITCH, -30);
                    for (int i = 0; i < craft.length; i++) {
                        controls[i] = craft[i].orbit().orElseThrow();
                        AstroState start = craft[i].astroState(now(helper)).orElseThrow();
                        Vec spin = i == 0 ? new Vec(-Math.PI / 6, 0, 0) : Vec.ZERO;
                        expected[i] = coreStep(start, i == 0 ? 200 : 0.1, 1, craft[i].pose().rotation(), spin);
                        int id = craft[i].getId();
                        check(helper, new PilotInput(id, 0, 0, true).handle(pilots[i]), "idle ignition refused");
                        checkFlight(helper, craft[i], 0, true, false);
                        for (int press = 0; press < 5; press++) {
                            check(helper, new PilotInput(id, 0, 1, false).handle(pilots[i]), "throttle refused");
                        }
                        checkFlight(helper, craft[i], 1, true, false);
                    }
                }))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity prograde = s.craftAt(0);
                    checkEndpoint(helper, prograde, expected[0]);
                    checkEndpoint(helper, retro[0], expected[1]);
                    checkFlight(helper, prograde, 1, true, true);
                    checkFlight(helper, retro[0], 1, false, false);
                    checkLateTracker(helper, prograde);
                    checkLateTracker(helper, retro[0]);
                    double up = readout(prograde, now(helper)).apoapsisAltitudeMetres();
                    double down = readout(retro[0], now(helper)).periapsisAltitudeMetres();
                    AstroState coastUp = ((CoastingOrbit.At) controls[0].stateAt(now(helper))).state();
                    AstroState coastDown = ((CoastingOrbit.At) controls[1].stateAt(now(helper))).state();
                    check(helper, up > NavigationReadout.of(Bodies.CATALOG, coastUp).apoapsisAltitudeMetres() + 1,
                            "prograde burn did not raise apoapsis");
                    check(helper, down < NavigationReadout.of(Bodies.CATALOG, coastDown).periapsisAltitudeMetres() - 1,
                            "retrograde burn did not lower periapsis");

                    CraftEntity restored = load(save(helper, prograde), s.level);
                    checkEndpoint(helper, restored, expected[0]);
                    checkFlight(helper, restored, 0, false, false);
                    check(helper, restored.craftId().equals(prograde.craftId())
                            && restored.pose().rotation().angleTo(prograde.pose().rotation()) < 1e-12,
                            "save/load lost identity or attitude");
                    input(s, prograde, 0, 0, true);
                    checkFlight(helper, prograde, 1, false, false);
                    checkLateTracker(helper, prograde);
                    check(helper, new PilotInput(retro[0].getId(), 0, 0, true).handle(retroPilot[0]), "pilot refused");
                    checkFlight(helper, retro[0], 1, false, false);
                }))
                .thenExecuteAfter(8, s.step(() -> {
                    CraftEntity prograde = s.craftAt(0);
                    checkCoast(helper, prograde, expected[0]);
                    checkCoast(helper, retro[0], expected[1]);
                    place(s, prograde);
                    checkFlight(helper, prograde, 0, false, false);
                    check(helper, fuel(prograde) == expected[0].propellant(), "orbit replacement refilled tank");
                    s.ok(s.operator(), "orbit " + retro[0].craftId() + " clear");
                    check(helper, retro[0].orbitTag().isEmpty(), "clear retained flight data on the wire");
                    check(helper, !new PilotInput(retro[0].getId(), 0, 1, true).handle(retroPilot[0]),
                            "controls accepted without an orbit");
                    place(s, retro[0]);
                    checkFlight(helper, retro[0], 0, false, false);
                    check(helper, fuel(retro[0]) == 0, "clear and replacement refilled tank");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void flightTimeoutAndHandoffDropStaleCommands(GameTestHelper helper) {
        Scene s = new Scene(helper, 303);
        long[] sentAt = new long[1];
        CompoundTag[] stopped = new CompoundTag[1];
        CraftPose[] stoppedPose = new CraftPose[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    place(s, craft);
                    check(helper, craft.board(s.player, 0) == null, "pilot could not board");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    sentAt[0] = now(helper);
                    input(s, s.craftAt(0), PilotInput.YAW_LEFT, 1, true);
                }))
                .thenExecuteAfter(9, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkFlight(helper, craft, 0.25, true, true);
                    check(helper, craft.orbit().orElseThrow().anchor().t() == sentAt[0] + 9 * TICK,
                            "last burn before the timeout was missing");
                }))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkFlight(helper, craft, 0.25, false, false);
                    check(helper, craft.orbit().orElseThrow().anchor().t() == sentAt[0] + 9 * TICK,
                            "stale input produced thrust at the deadline");
                    check(helper, craft.flightTelemetry().orElseThrow().appliedSteering().equals(Vec.ZERO),
                            "timeout did not release steering");
                    input(s, craft, 0, 0, false);
                    checkFlight(helper, craft, 0.25, false, false);
                    input(s, craft, PilotInput.YAW_LEFT, 0, true);

                    ServerPlayer newPilot = s.another();
                    check(helper, craft.board(s.player, 1) == null, "pilot could not change seats");
                    check(helper, craft.board(newPilot, 0) == null, "next pilot could not board");
                    checkFlight(helper, craft, 0, false, false);
                    check(helper, !new PilotInput(craft.getId(), PilotInput.PITCH_UP, 1, true).handle(s.player),
                            "old pilot still had authority");
                    check(helper, new PilotInput(craft.getId(), 0, 1, true).handle(newPilot), "new pilot refused");
                    newPilot.stopRiding();
                    checkFlight(helper, craft, 0, false, false);
                    stopped[0] = craft.orbitTag();
                    stoppedPose[0] = craft.pose();
                }))
                .thenExecuteAfter(2, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, craft.orbitTag().equals(stopped[0])
                                    && craft.pose().rotation().equals(stoppedPose[0].rotation()),
                            "handoff or exit left stale commands");
                    checkSeat(helper, craft, s.player, 1);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void flightDoesNotBackfillAMissedTick(GameTestHelper helper) {
        Scene s = new Scene(helper, 304);
        AstroState[] anchor = new AstroState[1];
        double[] fuel = new double[1];
        CraftPose[] pose = new CraftPose[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    place(s, craft);
                    check(helper, craft.board(s.player, 0) == null, "pilot could not board");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> input(s, s.craftAt(0), PilotInput.PITCH_UP, 1, true)))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkFlight(helper, craft, 0.25, true, true);
                    anchor[0] = craft.orbit().orElseThrow().anchor();
                    fuel[0] = fuel(craft);
                    pose[0] = craft.pose();
                    NeoForge.EVENT_BUS.addListener(EntityTickEvent.Pre.class, new Consumer<>() {
                        @Override
                        public void accept(EntityTickEvent.Pre event) {
                            if (event.getEntity() == craft) {
                                event.setCanceled(true);
                                NeoForge.EVENT_BUS.unregister(this);
                            }
                        }
                    });
                }))
                .thenExecuteAfter(2, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkFlight(helper, craft, 0, false, false);
                    check(helper, craft.orbit().orElseThrow().anchor().equals(anchor[0])
                            && fuel(craft) == fuel[0] && craft.pose().rotation().equals(pose[0].rotation()), "missed tick was backfilled");
                    input(s, craft, 0, 1, true);
                }))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkFlight(helper, craft, 0.25, true, true);
                    check(helper, craft.orbit().orElseThrow().anchor().t() == now(helper) && fuel(craft) < fuel[0],
                            "fresh input did not resume flight");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void flightRefusalPreservesTheCommittedState(GameTestHelper helper) {
        Scene s = new Scene(helper, 306);
        AstroState[] anchor = new AstroState[1];
        UUID[] id = new UUID[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    id[0] = craft.craftId();
                    // Finite legacy data, but CORE-06 refuses a zero-radius anchor.
                    anchor[0] = new AstroState(BodyCatalog.EARTH, now(helper) + TICK,
                            new StateVector(Vector3.ZERO, Vector3.ZERO));
                    craft.placeInOrbit(anchor[0]);
                    check(helper, craft.board(s.player, 0) == null, "pilot could not board");
                    input(s, craft, 0, 1, true);
                }))
                .thenExecuteAfter(3, s.step(() -> {
                    CraftRecord craft = Universe.of(TestSupport.server(helper)).craft(id[0]).orElseThrow();
                    check(helper, craft.orbit().anchor().equals(anchor[0]) && craft.fuelKg() == 200,
                            "refused burn changed the saved anchor or fuel");
                    // REGION-04 R12: no state, so no place in Minecraft for it or for those aboard.
                    check(helper, CraftPresence.loaded(craft) == null, "a craft without a state is in the world");
                    check(helper, craft.aboard().isEmpty() && !s.player.isPassenger() && s.player.isAlive()
                            && s.player.position().distanceTo(SpaceDimension.ENTRY) < 1e-6
                            && s.player.getHealth() == s.player.getMaxHealth(), "the pilot is not at the entry point");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "flightFreeze", timeoutTicks = 20000)
    public static void flightFreezesWithoutConsumingFuelOrTimingOut(GameTestHelper helper) {
        Scene s = new Scene(helper, 305);
        FlightState[] next = new FlightState[1];
        boolean[] stayedFrozen = new boolean[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    place(s, craft);
                    check(helper, craft.board(s.player, 0) == null, "pilot could not board");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> input(s, s.craftAt(0), PilotInput.PITCH_DOWN, 1, true)))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkFlight(helper, craft, 0.25, true, true);
                    CraftPose pose = craft.pose();
                    CompoundTag before = craft.orbitTag();
                    AstroState anchor = craft.orbit().orElseThrow().anchor();
                    next[0] = coreStep(anchor, fuel(craft), 0.25, pose.rotation(), new Vec(Math.PI / 4, 0, 0));
                    MinecraftServer server = TestSupport.server(helper);
                    CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
                    TestSupport.run(helper, source, "tick freeze");
                    NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, new Consumer<>() {
                        int ticks;

                        @Override
                        public void accept(ServerTickEvent.Pre event) {
                            if (++ticks == 24) {
                                NeoForge.EVENT_BUS.unregister(this);
                                server.tickRateManager().setFrozen(false);
                                stayedFrozen[0] = craft.orbitTag().equals(before)
                                        && craft.pose().rotation().equals(pose.rotation());
                            }
                        }
                    });
                }))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, stayedFrozen[0], "frozen flight spent fuel, changed pose, or timed out");
                    checkEndpoint(helper, craft, next[0]);
                    checkFlight(helper, craft, 0.25, true, true);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void flightFuelSaveCompatibility(GameTestHelper helper) {
        Level level = helper.getLevel();
        CraftEntity craft = CraftEntity.create(level, new CraftPose(Vec.ZERO, Quat.IDENTITY));
        CompoundTag tag = save(helper, craft);
        check(helper, tag.getDouble("CraftFuel") == 200, "a new tank is not full");
        tag.putDouble("CraftFuel", 0);
        check(helper, save(helper, load(tag, level)).getDouble("CraftFuel") == 0, "empty tank was refilled");
        tag.remove("CraftFuel");
        check(helper, save(helper, load(tag, level)).getDouble("CraftFuel") == 200, "legacy tank is not full");
        tag.putString("CraftFuel", "invalid");
        check(helper, save(helper, load(tag, level)).getDouble("CraftFuel") == 0, "malformed tank was refilled");
        helper.succeed();
    }

    static CompoundTag save(GameTestHelper helper, CraftEntity craft) {
        return TestSupport.entityData(craft);
    }

    static CraftEntity load(CompoundTag tag, Level level) {
        return (CraftEntity) EntityType.create(tag, level).orElseThrow();
    }

    static void place(Scene s, CraftEntity craft) {
        s.ok(s.operator(), "orbit " + craft.craftId() + " earth circular " + s.altitude);
    }

    static void input(Scene s, CraftEntity craft, int steering, int step, boolean toggle) {
        check(s.helper, new PilotInput(craft.getId(), steering, step, toggle).handle(s.player), "pilot input refused");
    }

    private static long now(GameTestHelper helper) {
        return WorldClock.of(TestSupport.server(helper)).micros();
    }

    static FlightState coreStep(AstroState start, double fuel, double throttle, Quat pose, Vec turn) {
        double mu = Bodies.CATALOG.body(start.body()).mu();
        long end = start.t() + TICK;
        Vector3 nose = astronomical(pose.apply(new Vec(0, 0, 1)));
        Vector3 angularVelocity = astronomical(pose.apply(turn));
        return ((FlightResult.Success) new FlightPath(mu, new Propulsion(1000, 20_000, 3000),
                new FlightState(start.t(), start.state(), fuel),
                List.of(new Burn(start.t(), end, throttle, nose, angularVelocity))).at(end)).state();
    }

    private static Vector3 astronomical(Vec nativeVector) {
        return new Vector3(nativeVector.x(), -nativeVector.z(), nativeVector.y());
    }

    private static double fuel(CraftEntity craft) {
        return craft.flightTelemetry().orElseThrow().fuelKg();
    }

    private static NavigationReadout readout(CraftEntity craft, long t) {
        return NavigationReadout.of(Bodies.CATALOG, craft.astroState(t).orElseThrow());
    }

    static void checkFlight(GameTestHelper helper, CraftEntity craft,
            double throttle, boolean enabled, boolean thrusting) {
        FlightTelemetry flight = craft.flightTelemetry().orElseThrow();
        check(helper, flight.throttle() == throttle && flight.engineEnabled() == enabled
                && flight.thrusting() == thrusting, "unexpected flight readings: " + flight);
    }

    static void checkLateTracker(GameTestHelper helper, CraftEntity craft) {
        var packet = new ClientboundSetEntityDataPacket(craft.getId(), craft.getEntityData().getNonDefaultValues());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), craft.level().registryAccess());
        CompoundTag received;
        try {
            ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buffer, packet);
            var decoded = ClientboundSetEntityDataPacket.STREAM_CODEC.decode(buffer);
            received = decoded.packedItems().stream()
                    .map(value -> value.value())
                    .filter(value -> value instanceof CompoundTag tag && tag.contains("Body"))
                    .map(CompoundTag.class::cast)
                    .findFirst().orElseThrow();
        } finally {
            buffer.release();
        }
        check(helper, OrbitTag.decode(received).anchor().equals(craft.orbit().orElseThrow().anchor()),
                "late tracker has a different orbit anchor");
        check(helper, FlightTelemetry.fromOrbitTag(received).equals(craft.flightTelemetry()),
                "late tracker has different flight readings");
    }

    private static void checkCoast(GameTestHelper helper, CraftEntity craft, FlightState lastBurn) {
        checkEndpoint(helper, craft, lastBurn);
        AstroState expected = ((CoastingOrbit.At) new CoastingOrbit(
                new AstroState(craft.orbit().orElseThrow().anchor().body(), lastBurn.time(), lastBurn.state()),
                Bodies.CATALOG).stateAt(now(helper))).state();
        check(helper, craft.astroState(now(helper)).orElseThrow().state().position()
                .minus(expected.state().position()).norm() < 1e-8, "coast diverged after cutoff");
    }

    static void checkEndpoint(GameTestHelper helper, CraftEntity craft, FlightState expected) {
        AstroState anchor = craft.orbit().orElseThrow().anchor();
        check(helper, anchor.t() == expected.time(), "wrong powered anchor time: " + anchor.t());
        check(helper, anchor.state().position().minus(expected.state().position()).norm() < 1e-8, "wrong position");
        check(helper, anchor.state().velocity().minus(expected.state().velocity()).norm() < 1e-9, "wrong velocity");
        check(helper, Math.abs(save(helper, craft).getDouble("CraftFuel") - expected.propellant()) < 1e-12,
                "wrong fuel");
    }

    private static void checkSeat(GameTestHelper helper, CraftEntity craft, ServerPlayer rider, int seat) {
        check(helper, craft.seatOf(rider) == seat && rider.getVehicle() == craft, "rider left seat " + seat);
        Vec eye = craft.pose().toWorld(CraftDesign.eye(seat));
        Vec actual = new Vec(rider.getX(), rider.getY() + rider.getEyeHeight(), rider.getZ());
        check(helper, actual.sub(eye).length() < 1e-8, "wrong eyes for seat " + seat);
    }

    private FlightControlsGameTests() {}
}
