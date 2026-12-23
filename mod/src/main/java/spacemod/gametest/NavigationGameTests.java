package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.server;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.clock.WorldClock;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.OrbitTag;
import spacemod.frames.AstroState;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.instruments.Fuel;
import spacemod.instruments.NavigationPanel;
import spacemod.instruments.NavigationReadout;
import spacemod.instruments.NavigationText;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Exercises the instrument path with a rider and the orbit tag received by clients. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NavigationGameTests {
    private static final double EARTH_MU = 3.98600435507e14;
    private static final double EARTH_RADIUS = 6_371_008.8;
    private static final String NUMBER = "(-?[0-9.]+)";
    private static final Pattern INFO = Pattern.compile(
            "universe time " + NUMBER + " s\\Rposition " + NUMBER + " " + NUMBER + " " + NUMBER
                    + " m\\Rvelocity " + NUMBER + " " + NUMBER + " " + NUMBER
                    + " m/s\\Raltitude " + NUMBER + " km, periapsis " + NUMBER + " km, apoapsis "
                    + NUMBER + " km, period " + NUMBER + " s");

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void panelValuesForACircularOrbit(GameTestHelper helper) {
        Scene s = new Scene(helper, 201);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = seatPilot(s);
                    String command = "orbit " + craft.craftId();
                    s.ok(s.operator(), command + " earth circular 400");
                    long t = now(helper);
                    Optional<CoastingOrbit> synced = syncedOrbit(craft);
                    NavigationReadout values = readout(synced, t);
                    double radius = EARTH_RADIUS + 400_000;
                    check(helper, values.body().equals(BodyCatalog.EARTH) && values.t() == t, "body or time");
                    near(helper, values.altitudeMetres(), 400_000, 1, "altitude");
                    near(helper, values.speedMetresPerSecond(), Math.sqrt(EARTH_MU / radius), 0.001, "speed");
                    near(helper, values.periapsisAltitudeMetres(), 400_000, 1, "periapsis");
                    near(helper, values.apoapsisAltitudeMetres(), 400_000, 1, "apoapsis");
                    near(helper, values.periodSeconds(), 2 * Math.PI * Math.sqrt(radius * radius * radius / EARTH_MU),
                            0.01, "period");
                    near(helper, values.position().minus(new Vector3(radius, 0, 0)).norm(), 0, 1, "position");
                    check(helper, craft.position().equals(s.at(0, 0, 0)), "placing moved the craft");
                    Vector3 nativePosition = new Vector3(craft.getX(), craft.getY(), craft.getZ());
                    check(helper, values.position().minus(nativePosition).norm() > 1_000_000,
                            "the display position should differ from native coordinates");
                    NavigationPanel.Readings readings = (NavigationPanel.Readings) panel(craft, synced, t);
                    check(helper, readings.craftId().equals(craft.shortId()) && readings.title().equals("Earth orbit"),
                            "wrong header");
                    check(helper, readings.values().fuel().equals("200 / 200 kg (100%)"), "wrong fuel row");
                    checkInfo(helper, s.ok(s.operator(), command + " info"), readings, t);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void panelFollowsAnEccentricOrbit(GameTestHelper helper) {
        Scene s = new Scene(helper, 202);
        NavigationReadout[] initial = new NavigationReadout[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = seatPilot(s);
                    String command = "orbit " + craft.craftId();
                    s.ok(s.operator(), command + " earth state 6871008.8 0 0 0 9593.8586 0");
                    long t = now(helper);
                    Optional<CoastingOrbit> synced = syncedOrbit(craft);
                    NavigationReadout values = readout(synced, t);
                    initial[0] = values;
                    double rp = 6_871_008.8;
                    double vp = 9593.8586;
                    double a = 1 / (2 / rp - vp * vp / EARTH_MU);
                    near(helper, values.periapsisAltitudeMetres(), rp - EARTH_RADIUS, 1, "periapsis");
                    near(helper, values.apoapsisAltitudeMetres(), 2 * a - rp - EARTH_RADIUS, 1, "apoapsis");
                    near(helper, values.periodSeconds(), 2 * Math.PI * Math.sqrt(a * a * a / EARTH_MU),
                            0.01, "period");
                    checkInfo(helper, s.ok(s.operator(), command + " info"),
                            (NavigationPanel.Readings) panel(craft, synced, t), t);
                }))
                .thenIdle(200)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    long t = now(helper);
                    Optional<CoastingOrbit> synced = syncedOrbit(craft);
                    NavigationReadout values = readout(synced, t);
                    check(helper, t > initial[0].t(), "clock did not advance");
                    check(helper, values.altitudeMetres() > initial[0].altitudeMetres(), "altitude did not rise");
                    check(helper, values.speedMetresPerSecond() < initial[0].speedMetresPerSecond(), "speed did not drop");
                    StateVector core = craft.astroState(t).orElseThrow().state();
                    near(helper, values.altitudeMetres(), core.position().norm() - EARTH_RADIUS, 1, "new altitude");
                    near(helper, values.speedMetresPerSecond(), core.velocity().norm(), 0.001, "new speed");
                    checkInfo(helper, s.ok(s.operator(), "orbit " + craft.craftId() + " info"),
                            (NavigationPanel.Readings) panel(craft, synced, t), t);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 20000)
    public static void panelStatesWithoutAnOrbit(GameTestHelper helper) {
        Scene s = new Scene(helper, 203);
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = seatPilot(s);
                    long t = now(helper);
                    NavigationPanel.Status absent =
                            new NavigationPanel.Status(craft.shortId(), "Navigation", "Not in orbit");
                    check(helper, panel(craft, syncedOrbit(craft), t).equals(absent), "expected no orbit");
                    String command = "orbit " + craft.craftId();
                    s.ok(s.operator(), command + " earth circular 400");
                    s.ok(s.operator(), command + " clear");
                    check(helper, panel(craft, syncedOrbit(craft), t).equals(absent), "clear did not remove readings");

                    craft.placeInOrbit(new AstroState(BodyCatalog.EARTH, t - 50_000,
                            new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(100, 0, 0))));
                    Optional<CoastingOrbit> radial = syncedOrbit(craft);
                    check(helper, radial.isPresent(), "radial orbit did not sync");
                    check(helper, panel(craft, radial, t)
                            .equals(new NavigationPanel.Status(craft.shortId(), "Earth navigation", "No orbit state")),
                            "expected no orbit state");
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static CraftEntity seatPilot(Scene s) {
        CraftEntity craft = s.craftAt(0);
        check(s.helper, craft.board(s.player, 0) == null, "could not seat player");
        check(s.helper, s.player.getVehicle() == craft && craft.seatOf(s.player) == 0, "player not in pilot seat");
        return craft;
    }

    private static long now(GameTestHelper helper) {
        return WorldClock.of(server(helper)).micros();
    }

    private static Optional<CoastingOrbit> syncedOrbit(CraftEntity craft) {
        return Optional.ofNullable(OrbitTag.decode(craft.orbitTag()));
    }

    private static NavigationReadout readout(Optional<CoastingOrbit> orbit, long t) {
        CoastingOrbit.At at = (CoastingOrbit.At) orbit.orElseThrow().stateAt(t);
        return NavigationReadout.of(Bodies.CATALOG, at.state());
    }

    static NavigationPanel panel(CraftEntity craft, Optional<CoastingOrbit> orbit, long t) {
        Optional<Fuel> fuel = FlightTelemetry.fromOrbitTag(craft.orbitTag())
                .map(reading -> new Fuel(
                        reading.fuelKg(), FlightTelemetry.CAPACITY_KG, reading.infiniteFuel()));
        return NavigationPanel.at(orbit, craft.shortId(), t, fuel);
    }

    private static void checkInfo(GameTestHelper helper, String info, NavigationPanel.Readings readings, long t) {
        Matcher numbers = INFO.matcher(info);
        check(helper, numbers.find(), "could not read info: " + info);
        NavigationText text = readings.values();
        near(helper, number(numbers, 1), t / 1e6, 0.000001, "info time");
        near(helper, displayed(text.altitude(), " km"), number(numbers, 8), 0.051, "displayed altitude");
        Vector3 velocity = new Vector3(number(numbers, 5), number(numbers, 6), number(numbers, 7));
        near(helper, displayed(text.speed(), " m/s"), velocity.norm(), 0.051, "displayed speed");
        near(helper, displayed(text.apoapsis(), " km"), number(numbers, 10), 0.051, "displayed apoapsis");
        near(helper, displayed(text.periapsis(), " km"), number(numbers, 9), 0.051, "displayed periapsis");
        String[] period = text.period().split("[hms ]+");
        double seconds = 3600 * Double.parseDouble(period[0]) + 60 * Double.parseDouble(period[1])
                + Double.parseDouble(period[2]);
        near(helper, seconds, number(numbers, 11), 0.551, "displayed period");
        near(helper, displayed(text.x(), ""), number(numbers, 2) / 1000, 0.051, "displayed X");
        near(helper, displayed(text.y(), ""), number(numbers, 3) / 1000, 0.051, "displayed Y");
        near(helper, displayed(text.z(), ""), number(numbers, 4) / 1000, 0.051, "displayed Z");
    }

    private static double number(Matcher numbers, int index) {
        return Double.parseDouble(numbers.group(index));
    }

    private static double displayed(String value, String unit) {
        return Double.parseDouble(value.substring(0, value.length() - unit.length()).replace(",", ""));
    }

    private static void near(GameTestHelper helper, double actual, double expected, double tolerance, String label) {
        check(helper, Math.abs(actual - expected) <= tolerance, label + ": expected " + expected + ", got " + actual);
    }

    private NavigationGameTests() {}
}
