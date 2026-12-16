package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.server;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.bodies.BodyCatalog;
import spacemod.clock.WorldClock;
import spacemod.coast.Bodies;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.BodyAxes;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.orbit.Vector3;
import spacemod.sky.CraftSky;
import spacemod.sky.SkyBody;
import spacemod.sky.SkyScene;
import spacemod.sky.SkyVector;

/** BODY-02: the craft scene draws both maps at the time of the displayed astronomical state. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SkyGameTests {
    private record Sample(long time, BodyAxes earth, BodyAxes moon) {}

    @GameTest(template = "empty", batch = "body02Sky", timeoutTicks = 20000)
    public static void mapsTurnWithTheServerClock(GameTestHelper helper) {
        Scene s = new Scene(helper, 109);
        Sample[] first = new Sample[1];
        s.start()
                .thenExecute(s.step(() -> s.ok(s.operator(), "spawn " + s.coords(0, 0, 0))))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity craft = s.craftAt(0);
                    s.ok(s.operator(), "orbit " + craft.craftId() + " earth circular 400");
                    first[0] = sample(helper, craft);
                }))
                .thenIdle(40)
                .thenExecute(s.step(() -> {
                    Sample before = first[0];
                    Sample after = sample(helper, s.craftAt(0));
                    double seconds = (after.time() - before.time()) / 1e6;
                    check(helper, seconds > 0, "the server clock did not advance");
                    checkTurn(helper, BodyCatalog.EARTH, before.earth(), after.earth(),
                            2 * Math.PI * seconds / 86_164.0989);
                    checkTurn(helper, BodyCatalog.MOON, before.moon(), after.moon(),
                            2 * Math.PI * seconds / 2_371_843.623348489);
                }))
                .thenExecute(s::close)
                .thenSucceed();
    }

    private static Sample sample(GameTestHelper helper, CraftEntity craft) {
        long t = WorldClock.of(server(helper)).micros();
        AstroState state = craft.astroState(t).orElseThrow();
        check(helper, state.t() == t, "craft state time differs from the server clock");
        SkyScene sky = CraftSky.scene(Bodies.CATALOG, state);
        SkyBody earth = body(sky, BodyCatalog.EARTH);
        SkyBody moon = body(sky, BodyCatalog.MOON);
        for (SkyBody mapped : new SkyBody[] {earth, moon}) {
            check(helper, Bodies.CATALOG.axes(mapped.id(), t).equals(mapped.orientation()),
                    mapped.id() + " map has the wrong orientation at " + t);
        }
        checkLunarNearSide(helper, earth, moon);
        return new Sample(t, earth.orientation(), moon.orientation());
    }

    private static SkyBody body(SkyScene sky, String id) {
        return sky.bodies().stream().filter(b -> b.id().equals(id)).findFirst().orElseThrow();
    }

    private static void checkTurn(GameTestHelper helper, String id, BodyAxes before,
            BodyAxes after, double expected) {
        Vector3 prime = before.primeMeridian();
        Vector3 turned = after.primeMeridian();
        double angle = Math.atan2(before.pole().dot(prime.cross(turned)), prime.dot(turned));
        check(helper, before.pole().equals(after.pole()), id + " pole moved");
        check(helper, Math.abs(angle - expected) < 1e-9,
                id + " turned " + angle + " rad, expected " + expected);
    }

    private static void checkLunarNearSide(GameTestHelper helper, SkyBody earth, SkyBody moon) {
        SkyVector separation = earth.centre().minus(moon.centre());
        Vector3 toEarth = new Vector3(separation.x(), separation.y(), separation.z());
        BodyAxes basis = moon.orientation();
        double x = basis.primeMeridian().dot(toEarth);
        double y = basis.east().dot(toEarth);
        double z = basis.pole().dot(toEarth);
        double longitude = Math.toDegrees(Math.atan2(y, x));
        double latitude = Math.toDegrees(Math.atan2(z, Math.hypot(x, y)));
        double fromPrime = Math.toDegrees(Math.atan2(Math.hypot(y, z), x));
        check(helper, Math.abs(longitude) <= 6.5 && Math.abs(latitude) <= 5.2 && fromPrime <= 8,
                "sub-Earth point on the Moon: lat " + latitude + ", lon " + longitude
                        + ", angle from prime meridian " + fromPrime);
    }

    private SkyGameTests() {}
}
