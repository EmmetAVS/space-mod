package region02.gametest;

import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import region02.ScenarioRun;
import region02.Transfer;
import region02.math.DecisionSimulator;
import region02.math.Scenarios;
import region02.math.Thresholds;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;

/**
 * Every scenario of spec R5 through the game, by each procedure, with two seated players in the
 * first two craft: the merges and splits the simulator gives, and states, seats, membership and
 * mapping error at every tick.
 */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScenarioGameTests {
    private static void run(GameTestHelper helper, String name, String procedure, boolean projected) {
        Run r = new Run(helper);
        Thresholds limits = Thresholds.DEFAULT.withProjected(projected);
        r.manager().thresholds(limits);
        r.manager().procedure(procedure);
        DecisionSimulator.Outcome expected = DecisionSimulator.run(Scenarios.of(name), limits, 0);
        ScenarioRun run = ScenarioRun.start(r.manager(), name);
        ServerPlayer a = r.join();
        ServerPlayer b = r.join();
        int ticks = (int) (run.scenario().seconds() * 20) + 100;
        helper.startSequence()
                .thenExecuteAfter(3, () -> {
                    List<CraftEntity> craft = r.craft(run.craft());
                    r.sit(a, craft.get(0), 0);
                    r.sit(b, craft.get(1), 0);
                    r.watch();
                })
                .thenExecuteFor(ticks, () -> {
                    r.clients();
                    r.sent(a);
                    r.sent(b);
                    r.checkInvariant();
                })
                .thenExecute(() -> {
                    List<Transfer.Result> results = r.manager().results();
                    String pattern = results.stream()
                            .filter(t -> t.kind().equals("merge") || t.kind().equals("split"))
                            .map(t -> t.kind().equals("merge") ? "M" : "S")
                            .collect(Collectors.joining());
                    for (Transfer.Result t : results) {
                        r.check(t.statesIdentical() && t.seatsSame() && t.exclusive() && t.mappingError() <= 0.001,
                                "a transfer did not preserve: " + t);
                    }
                    CraftEntity first = r.manager().entity(run.craft().get(0));
                    CraftEntity second = r.manager().entity(run.craft().get(1));
                    r.check(a.getVehicle() == first && b.getVehicle() == second, "a player left their seat");
                    System.out.println("REGION-02 scenario " + name + " " + procedure + (projected ? " projected" : "")
                            + ": " + pattern + ", transfers " + results.stream().map(t -> t.kind() + "/"
                                    + t.procedure() + "/" + Math.round(t.shift())).collect(Collectors.toList()));
                    r.check(pattern.equals(expected.pattern()), "merges and splits " + pattern + ", the simulator says "
                            + expected.pattern());
                    r.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "r2s01", timeoutTicks = 40000)
    public static void approachDistant(GameTestHelper helper) {
        run(helper, "approach", "distant", false);
    }

    @GameTest(template = "empty", batch = "r2s02", timeoutTicks = 40000)
    public static void approachNear(GameTestHelper helper) {
        run(helper, "approach", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s03", timeoutTicks = 40000)
    public static void rejoinDistant(GameTestHelper helper) {
        run(helper, "rejoin", "distant", false);
    }

    @GameTest(template = "empty", batch = "r2s04", timeoutTicks = 40000)
    public static void rejoinNear(GameTestHelper helper) {
        run(helper, "rejoin", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s05", timeoutTicks = 40000)
    public static void rejoinThroughNear(GameTestHelper helper) {
        run(helper, "rejoin-through", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s06", timeoutTicks = 40000)
    public static void oscillateDistant(GameTestHelper helper) {
        run(helper, "oscillate", "distant", false);
    }

    @GameTest(template = "empty", batch = "r2s07", timeoutTicks = 40000)
    public static void oscillateNear(GameTestHelper helper) {
        run(helper, "oscillate", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s08", timeoutTicks = 40000)
    public static void oscillateWideNear(GameTestHelper helper) {
        run(helper, "oscillate-wide", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s09", timeoutTicks = 40000)
    public static void oscillateWideDistant(GameTestHelper helper) {
        run(helper, "oscillate-wide", "distant", false);
    }

    @GameTest(template = "empty", batch = "r2s10", timeoutTicks = 40000)
    public static void swarmNear(GameTestHelper helper) {
        run(helper, "swarm", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s11", timeoutTicks = 40000)
    public static void swarmDistant(GameTestHelper helper) {
        run(helper, "swarm", "distant", false);
    }

    @GameTest(template = "empty", batch = "r2s12", timeoutTicks = 40000)
    public static void chainNear(GameTestHelper helper) {
        run(helper, "chain", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s13", timeoutTicks = 40000)
    public static void chainDistant(GameTestHelper helper) {
        run(helper, "chain", "distant", false);
    }

    @GameTest(template = "empty", batch = "r2s14", timeoutTicks = 40000)
    public static void flybyNear(GameTestHelper helper) {
        run(helper, "flyby", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s15", timeoutTicks = 40000)
    public static void flybyDistant(GameTestHelper helper) {
        run(helper, "flyby", "distant", false);
    }

    @GameTest(template = "empty", batch = "r2s16", timeoutTicks = 40000)
    public static void flybyProjected(GameTestHelper helper) {
        run(helper, "flyby", "near", true);
    }

    @GameTest(template = "empty", batch = "r2s17", timeoutTicks = 40000)
    public static void departUnderThrustNear(GameTestHelper helper) {
        run(helper, "depart-scripted", "near", false);
    }

    @GameTest(template = "empty", batch = "r2s18", timeoutTicks = 40000)
    public static void departUnderThrustDistant(GameTestHelper helper) {
        run(helper, "depart-scripted", "distant", false);
    }
}
