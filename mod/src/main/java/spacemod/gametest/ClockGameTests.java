package spacemod.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.clock.WorldClock;
import spacemod.universe.Universe;
import spacemod.coast.Bodies;

/**
 * Tests of the astronomical clock. Test callbacks run inside the tick, before the clock's
 * Post-tick advance, so two readings N ticks apart differ by exactly N advances.
 */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClockGameTests {
    private static final long TICK = 50_000L;

    @GameTest(template = "empty", batch = "clockRate")
    public static void advancesFiftyMillisecondsPerTick(GameTestHelper helper) {
        long start = micros(helper);
        helper.runAfterDelay(1, () -> expect(helper, start + TICK, "after 1 tick"));
        helper.runAfterDelay(40, () -> {
            expect(helper, start + 40 * TICK, "after 40 ticks");
            helper.succeed();
        });
    }

    // Own batch: day time and game rules are shared by the whole server.
    @GameTest(template = "empty", batch = "clockDayTime")
    public static void independentOfDayTime(GameTestHelper helper) {
        MinecraftServer server = TestSupport.server(helper);
        CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
        GameRules.BooleanValue cycle = server.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
        boolean cycleBefore = cycle.get();
        long start = micros(helper);

        cycle.set(true, server);
        TestSupport.run(helper, source, "time set 18000");
        expect(helper, start, "right after moving day time forward");
        helper.runAfterDelay(20, () -> {
            expect(helper, start + 20 * TICK, "20 ticks with the daylight cycle on");
            TestSupport.run(helper, source, "gamerule doDaylightCycle false");
            TestSupport.run(helper, source, "time set 100");
            expect(helper, start + 20 * TICK, "right after moving day time back");
        });
        helper.runAfterDelay(40, () -> {
            boolean cycleOff = !cycle.get();
            cycle.set(cycleBefore, server);
            TestSupport.check(helper, cycleOff, "doDaylightCycle was not turned off");
            expect(helper, start + 40 * TICK, "20 more ticks with the daylight cycle off");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "clockSave")
    public static void savedWithTheWorld(GameTestHelper helper) {
        long first = saveAndReadBack(helper);
        // A second save must replace the first: the value has to be marked dirty as it changes.
        helper.runAfterDelay(5, () -> {
            long second = saveAndReadBack(helper);
            TestSupport.check(helper, second == first + 5 * TICK,
                    "expected " + (first + 5 * TICK) + " on disk, found " + second);
            helper.succeed();
        });
    }

    private static long saveAndReadBack(GameTestHelper helper) {
        MinecraftServer server = TestSupport.server(helper);
        long live = micros(helper);
        TestSupport.check(helper, server.saveEverything(true, true, true), "world did not save");
        IOUtilities.waitUntilIOWorkerComplete();
        Path folder = server.getWorldPath(LevelResource.ROOT).resolve("data");
        TestSupport.check(helper, Files.isRegularFile(folder.resolve(Universe.NAME + ".dat")),
                "no clock file in " + folder);
        DimensionDataStorage fresh = new DimensionDataStorage(
                folder.toFile(), server.getFixerUpper(), server.registryAccess());
        Universe loaded = fresh.get(Universe.FACTORY, Universe.NAME);
        TestSupport.check(helper, loaded != null, "clock file could not be read");
        TestSupport.check(helper, loaded != Universe.of(server), "not a fresh instance");
        TestSupport.check(helper, loaded.micros() == live,
                "live clock is " + live + " but the file holds " + loaded.micros());
        BodyCatalog restarted = new BodyCatalog();
        for (Body body : restarted.bodies()) {
            String id = body.id();
            TestSupport.check(helper, Bodies.CATALOG.axes(id, live)
                    .equals(restarted.axes(id, loaded.micros())), id + " axes changed after reload");
        }
        return loaded.micros();
    }

    /**
     * The GameTest ticker does not run while the game is frozen, but server tick events do, so the
     * freezing, stepping and unfreezing is driven from a tick listener and only the verdict is
     * read from the test. Own batch: freezing stops every other running test.
     */
    @GameTest(template = "empty", batch = "clockFreeze", timeoutTicks = 200)
    public static void freezeStopsItAndStepAdvancesIt(GameTestHelper helper) {
        MinecraftServer server = TestSupport.server(helper);
        CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
        List<String> failures = new ArrayList<>();
        boolean[] finished = {false};
        Consumer<ServerTickEvent.Pre> driver = new Consumer<>() {
            int tick;
            long frozenAt;

            @Override
            public void accept(ServerTickEvent.Pre event) {
                long now = WorldClock.of(server).micros();
                tick++;
                try {
                    if (tick == 1) {
                        frozenAt = now;
                    } else if (tick == 31) {
                        if (now != frozenAt) {
                            failures.add("30 frozen ticks moved the clock by " + (now - frozenAt));
                        }
                        TestSupport.run(helper, source, "tick step 20");
                    } else if (tick == 81) {
                        // 20 stepped ticks, then 30 frozen ones: neither more nor fewer advances.
                        if (now != frozenAt + 20 * TICK) {
                            failures.add("step 20 moved the clock by " + (now - frozenAt));
                        }
                        finish();
                    }
                } catch (RuntimeException e) {
                    failures.add(e.toString());
                    finish();
                }
            }

            private void finish() {
                NeoForge.EVENT_BUS.unregister(this);
                server.tickRateManager().setFrozenTicksToRun(0);
                server.tickRateManager().setFrozen(false);
                finished[0] = true;
            }
        };
        TestSupport.run(helper, source, "tick freeze");
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, driver);
        helper.succeedWhen(() -> {
            TestSupport.check(helper, finished[0], "freeze and step sequence still running");
            TestSupport.check(helper, failures.isEmpty(), String.join("; ", failures));
        });
    }

    @GameTest(template = "empty", batch = "clockCommand")
    public static void commandReportsTheClockToGamemastersOnly(GameTestHelper helper) {
        MinecraftServer server = TestSupport.server(helper);
        List<String> output = new ArrayList<>();
        CommandSource capture = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message.getString());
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
        };
        CommandSourceStack source = server.createCommandSourceStack().withSource(capture);
        long before = micros(helper);
        TestSupport.check(helper,
                !TestSupport.runs(server, source.withPermission(1), "spacemod clock"),
                "permission level 1 could run the command");
        TestSupport.run(helper, source.withPermission(2), "spacemod clock");
        String expected = "Universe time: " + before + " µs ("
                + java.math.BigDecimal.valueOf(before, 6).toPlainString() + " s)";
        TestSupport.check(helper, output.equals(List.of(expected)),
                "expected [" + expected + "], got " + output);
        expect(helper, before, "after running the command");
        helper.succeed();
    }

    private static long micros(GameTestHelper helper) {
        return WorldClock.of(TestSupport.server(helper)).micros();
    }

    private static void expect(GameTestHelper helper, long expected, String when) {
        long actual = micros(helper);
        TestSupport.check(helper, actual == expected,
                when + ": expected " + expected + " µs, clock reads " + actual);
    }
}
