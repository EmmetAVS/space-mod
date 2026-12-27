package spacemod.gametest;

import static spacemod.gametest.FlightControlsGameTests.checkFlight;
import static spacemod.gametest.FlightControlsGameTests.checkLateTracker;
import static spacemod.gametest.FlightControlsGameTests.coreStep;
import static spacemod.gametest.FlightControlsGameTests.input;
import static spacemod.gametest.FlightControlsGameTests.load;
import static spacemod.gametest.FlightControlsGameTests.place;
import static spacemod.gametest.FlightControlsGameTests.save;
import static spacemod.gametest.TestSupport.check;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.clock.WorldClock;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.PilotInput;
import spacemod.craft.math.Vec;
import spacemod.flight.FlightState;
import spacemod.frames.AstroState;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.instruments.NavigationPanel;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;
import spacemod.universe.UniverseFile;

/** CTRL-02 development tests through the operator commands and the production flight path. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FuelCommandGameTests {
    private static final long TICK = 50_000;
    /** One tick at full throttle: 20 kN at 3 km/s for 50 ms. */
    private static final double TICK_PROPELLANT = 20_000 / 3000.0 * 0.05;

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void fuelCommandsChangeOnlyWhatTheySet(GameTestHelper helper) {
        Scene s = new Scene(helper, 501);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    // Without an orbit the tank is still settable.
                    set(s, craft, "fuel 10");
                    check(helper, tank(helper, craft) == 10, "not set without an orbit");
                    set(s, craft, "fuel full");
                    place(s, craft);
                    check(helper, craft.board(s.player, 0) == null, "pilot could not board");
                    input(s, craft, 0, 1, true);
                    AstroState anchor = craft.orbit().orElseThrow().anchor();
                    Object pose = craft.pose();

                    String said = set(s, craft, "fuel 100");
                    check(helper, said.contains(craft.shortId()) && said.contains("100"), "report: " + said);
                    checkTank(helper, craft, 100, false);
                    checkFlight(helper, craft, 0.25, true, false);
                    set(s, craft, "fuel full");
                    checkTank(helper, craft, 200, false);
                    set(s, craft, "fuel 200");
                    set(s, craft, "fuel 12.5");
                    checkTank(helper, craft, 12.5, false);
                    said = set(s, craft, "infinite-fuel on");
                    check(helper, said.contains(craft.shortId()) && said.contains("on"), "report: " + said);
                    checkTank(helper, craft, 12.5, true);
                    checkFlight(helper, craft, 0.25, true, false);
                    checkLateTracker(helper, craft);
                    set(s, craft, "infinite-fuel off");
                    checkTank(helper, craft, 12.5, false);
                    checkFlight(helper, craft, 0.25, true, false);
                    check(helper, craft.orbit().orElseThrow().anchor().equals(anchor) && craft.pose().equals(pose)
                            && craft.seatOf(s.player) == 0, "a fuel command changed the flight");

                    // Emptying the tank stops the engine; filling it does not start it.
                    set(s, craft, "fuel 0");
                    checkTank(helper, craft, 0, false);
                    checkFlight(helper, craft, 0.25, false, false);
                    set(s, craft, "fuel 50");
                    checkFlight(helper, craft, 0.25, false, false);

                    // Switching on fills an empty tank, also when the flag is already on.
                    set(s, craft, "fuel 0");
                    set(s, craft, "infinite-fuel on");
                    checkTank(helper, craft, 200, true);
                    checkFlight(helper, craft, 0.25, false, false);
                    input(s, craft, 0, 0, true);
                    set(s, craft, "fuel 0");
                    checkTank(helper, craft, 0, true);
                    input(s, craft, 0, 0, true);
                    checkFlight(helper, craft, 0.25, false, false);
                    set(s, craft, "infinite-fuel on");
                    checkTank(helper, craft, 200, true);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void fuelCommandRefusalsChangeNothing(GameTestHelper helper) {
        Scene s = new Scene(helper, 502);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    set(s, craft, "fuel 100");
                    CompoundTag before = save(helper, craft);
                    String start = "set " + craft.craftId() + " ";
                    for (String end : new String[] {"fuel 1", "fuel full", "infinite-fuel on", "infinite-fuel off"}) {
                        s.refused(s.operator().withPermission(1), start + end, "craft commands need permission level 2");
                        s.refused(s.operator(), "set zzzz " + end, "no craft has an ID starting with zzzz");
                    }
                    String huge = "9".repeat(400);
                    CommandSourceStack op = s.operator().withPermission(2);
                    for (String amount : new String[] {"-1", "-0.001", "200.001", "250", huge, "-" + huge}) {
                        s.refused(op, start + "fuel " + amount, "the fuel must be a finite number from 0 to 200 kg");
                    }
                    check(helper, save(helper, craft).equals(before), "a refused command changed the craft");
                    // Sixteen more IDs, so that two share a first digit.
                    for (int i = 0; i < 16; i++) {
                        s.ok(s.operator(), "spawn " + s.coords(0, 0, 0));
                    }
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    Set<Character> seen = new HashSet<>();
                    Character shared = null;
                    for (CraftEntity craft : s.craft()) {
                        if (!seen.add(craft.craftId().toString().charAt(0))) {
                            shared = craft.craftId().toString().charAt(0);
                        }
                    }
                    double[] before = s.craft().stream().mapToDouble(c -> tank(helper, c)).toArray();
                    s.refused(s.operator(), "set " + shared + " fuel 5", "craft have an ID starting with");
                    s.refused(s.operator(), "set " + shared + " infinite-fuel on",
                            "craft have an ID starting with");
                    check(helper, java.util.Arrays.equals(before,
                            s.craft().stream().mapToDouble(c -> tank(helper, c)).toArray())
                            && s.craft().stream().noneMatch(c -> save(helper, c).getBoolean("CraftInfiniteFuel")),
                            "an ambiguous prefix changed a craft");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    /** 35 s at full throttle, longer than the 30 s a full tank lasts. */
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void fuelInfiniteLongBurnDoesNotDrain(GameTestHelper helper) {
        Scene s = new Scene(helper, 503);
        AstroState[] start = new AstroState[1];
        GameTestSequence sequence = ignite(s, "fuel 150", "infinite-fuel on", start);
        // Input lapses after half a second, so the pilot keeps sending.
        for (int i = 0; i < 100; i++) {
            sequence = sequence.thenExecuteAfter(7, s.step(() -> input(s, s.craftAt(0), 0, 0, false)));
        }
        sequence.thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    AstroState anchor = craft.orbit().orElseThrow().anchor();
                    long ticks = (anchor.t() - start[0].t()) / TICK;
                    check(helper, ticks >= 700, "burned only " + ticks + " ticks");
                    checkTank(helper, craft, 150, true);
                    checkFlight(helper, craft, 1, true, true);
                    AstroState state = start[0];
                    for (int i = 0; i < ticks; i++) {
                        FlightState next = coreStep(state, 150, 1, craft.pose().rotation(), Vec.ZERO);
                        state = new AstroState(state.body(), next.time(), next.state());
                    }
                    check(helper, anchor.state().position().minus(state.state().position()).norm() < 1e-3
                            && anchor.state().velocity().minus(state.state().velocity()).norm() < 1e-6,
                            "not the burn of a constant 150 kg: " + anchor + " expected " + state);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void fuelInfiniteSwitchedOffDrainsToCutoff(GameTestHelper helper) {
        Scene s = new Scene(helper, 504);
        AstroState[] start = new AstroState[1];
        ignite(s, "fuel 1", "infinite-fuel on", start)
                .thenExecuteAfter(8, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkTank(helper, craft, 1, true);
                    checkFlight(helper, craft, 1, true, true);
                    set(s, craft, "infinite-fuel off");
                    checkTank(helper, craft, 1, false);
                    checkFlight(helper, craft, 1, true, true);
                    input(s, craft, 0, 0, false); // Keep the input from lapsing.
                }))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    check(helper, Math.abs(tank(helper, craft) - (1 - TICK_PROPELLANT)) < 1e-9,
                            "did not drain one tick: " + tank(helper, craft));
                }))
                .thenExecuteAfter(4, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkTank(helper, craft, 0, false);
                    checkFlight(helper, craft, 1, false, false);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    /** Less than one tick's propellant: a whole tick still burns, and the amount stays. */
    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void fuelInfiniteTinyAmountBurnsWholeTicks(GameTestHelper helper) {
        Scene s = new Scene(helper, 505);
        AstroState[] start = new AstroState[1];
        FlightState[] expected = new FlightState[1];
        ignite(s, "fuel 0.1", "infinite-fuel on", start)
                .thenExecute(s.step(() -> expected[0] = coreStep(
                        start[0], TICK_PROPELLANT, 1, s.craftAt(0).pose().rotation(), Vec.ZERO)))
                .thenExecuteAfter(1, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    AstroState anchor = craft.orbit().orElseThrow().anchor();
                    check(helper, anchor.t() == expected[0].time()
                            && anchor.state().velocity().minus(expected[0].state().velocity()).norm() < 1e-9,
                            "the tick was not burned whole");
                    checkTank(helper, craft, 0.1, true);
                    checkFlight(helper, craft, 1, true, true);
                }))
                .thenExecuteAfter(5, s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    checkTank(helper, craft, 0.1, true);
                    checkFlight(helper, craft, 1, true, true);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void fuelSettingsSurviveReload(GameTestHelper helper) {
        Scene s = new Scene(helper, 506);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    place(s, craft);
                    check(helper, craft.board(s.player, 0) == null, "pilot could not board");
                    set(s, craft, "fuel 42");
                    set(s, craft, "infinite-fuel on");
                    input(s, craft, 0, 1, true);

                    CompoundTag tag = save(helper, craft);
                    CraftEntity restored = load(tag, s.level);
                    checkTank(helper, restored, 42, true);
                    checkFlight(helper, restored, 0, false, false);

                    checkUniverseFile(helper, craft, 42, true);

                    tag.remove("CraftInfiniteFuel");
                    checkTank(helper, load(tag, s.level), 42, false);

                    set(s, craft, "fuel 0");
                    checkTank(helper, load(save(helper, craft), s.level), 0, true);
                    checkUniverseFile(helper, craft, 0, true);
                    set(s, craft, "infinite-fuel off");
                    checkUniverseFile(helper, craft, 0, false);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    /** What a restart reads: the universe file, which is where a craft is saved (PERSIST-01). */
    private static void checkUniverseFile(GameTestHelper helper, CraftEntity craft, double kg, boolean infinite) {
        Universe universe = Universe.of(TestSupport.server(helper));
        CraftRecord read = UniverseFile.read(UniverseFile.write(universe, new CompoundTag()))
                .craft(craft.craftId()).orElseThrow();
        check(helper, read.fuelKg() == kg && read.infiniteFuel() == infinite,
                "universe file holds " + read.fuelKg() + " kg, infinite " + read.infiniteFuel());
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void fuelRowShowsInfiniteFuel(GameTestHelper helper) {
        Scene s = new Scene(helper, 507);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    place(s, craft);
                    set(s, craft, "infinite-fuel on");
                    checkRow(helper, craft, "200 / 200 kg (100%), infinite fuel");
                    set(s, craft, "infinite-fuel off");
                    checkRow(helper, craft, "200 / 200 kg (100%)");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    /** A craft in orbit with the tank set and its pilot just lit at full throttle. */
    static GameTestSequence ignite(Scene s, String fuel, String flag, AstroState[] start) {
        return s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    place(s, craft);
                    check(s.helper, craft.board(s.player, 0) == null, "pilot could not board");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    set(s, craft, fuel);
                    set(s, craft, flag);
                    long now = WorldClock.of(TestSupport.server(s.helper)).micros();
                    start[0] = ((CoastingOrbit.At) craft.orbit().orElseThrow().stateAt(now)).state();
                    light(s, craft);
                    checkFlight(s.helper, craft, 1, true, false);
                }));
    }

    /** The pilot lights the engine at full throttle. */
    static void light(Scene s, CraftEntity craft) {
        input(s, craft, 0, 1, true);
        for (int press = 0; press < 3; press++) {
            input(s, craft, 0, 1, false);
        }
    }

    private static String set(Scene s, CraftEntity craft, String setting) {
        return s.ok(s.operator(), "set " + craft.craftId() + " " + setting);
    }

    /** The saved amount, which a craft without an orbit also has. */
    private static double tank(GameTestHelper helper, CraftEntity craft) {
        return save(helper, craft).getDouble("CraftFuel");
    }

    /** The saved tank and the readings clients are given must both say this. */
    private static void checkTank(GameTestHelper helper, CraftEntity craft, double kg, boolean infinite) {
        FlightTelemetry flight = craft.flightTelemetry().orElseThrow();
        check(helper, flight.fuelKg() == kg && flight.infiniteFuel() == infinite, "unexpected tank: " + flight);
        check(helper, tank(helper, craft) == kg
                && save(helper, craft).getBoolean("CraftInfiniteFuel") == infinite, "unexpected saved tank");
    }

    private static void checkRow(GameTestHelper helper, CraftEntity craft, String expected) {
        long now = WorldClock.of(TestSupport.server(helper)).micros();
        String row = ((NavigationPanel.Readings) NavigationGameTests.panel(craft, craft.orbit(), now))
                .values().fuel();
        check(helper, row.equals(expected), "fuel row: " + row);
    }

    private FuelCommandGameTests() {}
}
