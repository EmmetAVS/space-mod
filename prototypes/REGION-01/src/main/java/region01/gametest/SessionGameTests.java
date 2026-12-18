package region01.gametest;

import com.mojang.logging.LogUtils;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import region01.Region;
import region01.net.Payloads;
import region01.session.SessionRunner;
import region01.session.SessionSteps;
import spacemod.SpaceMod;

/**
 * The whole scripted session (spec R5) with two players who are only server-side, sprints shortened:
 * every step must set up and finish, no recentring may change anything, and every tick's mapping
 * holds. What the players see is for the session itself.
 */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SessionGameTests {
    private static final Logger LOG = LogUtils.getLogger();

    @GameTest(template = "empty", batch = "region01session", timeoutTicks = 200000)
    public static void wholeStepListRuns(GameTestHelper helper) {
        Scene s = new Scene(helper, 40);
        ServerPlayer a = s.player(0, 0, 0);
        ServerPlayer b = s.player(0, 0, 3);
        SessionRunner runner = SessionRunner.start(s.server,
                new SessionRunner.Config(List.of(a.getScoreboardName(), b.getScoreboardName()), 0.05, 0.01, false), 1);
        double[] error = new double[1];
        Set<String> broken = new LinkedHashSet<>();
        // By identity: two jumps of the same size have equal results.
        Set<Region.Result> recentrings = Collections.newSetFromMap(new IdentityHashMap<>());
        Consumer<ServerTickEvent.Post> watch = event -> {
            for (Region region : s.regions().regions()) {
                error[0] = Math.max(error[0], region.largestError());
                Region.Result last = region.last();
                if (last != null && recentrings.add(last) && !(last.statesIdentical() && last.seatsSame()
                        && last.pairwiseChange() <= 0.001)) {
                    broken.add(last.toString());
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, watch);
        // The keys, once the first step runs: pause, resume, mark, rate and repeat.
        boolean[] pressed = new boolean[1];
        Consumer<ServerTickEvent.Post> keys = event -> {
            if (!pressed[0] && runner.running().endsWith("-1")) {
                pressed[0] = true;
                String name = a.getScoreboardName();
                for (int action : new int[] {Payloads.Key.PAUSE, Payloads.Key.PAUSE, Payloads.Key.MARK}) {
                    runner.key(name, action, 0);
                }
                runner.key(name, Payloads.Key.RATE, 4);
                runner.key(name, Payloads.Key.REPEAT, 0);
            }
        };
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, keys);
        helper.startSequence().thenWaitUntil(() -> s.check(runner.finished(), "the session is still running"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(watch);
                    NeoForge.EVENT_BUS.unregister(keys);
                    s.check(pressed[0], "the first step never ran");
                    SessionRunner.stop();
                    LOG.info("REGION01-MEASURE session steps={} recentrings={} largest_mapping_error={} failures={}",
                            SessionSteps.all().size(), recentrings.size(), error[0], runner.failures());
                    s.check(runner.failures().isEmpty(), "failures: " + runner.failures());
                    s.check(broken.isEmpty(), "a recentring changed something: " + broken);
                    long jumps = SessionSteps.all().stream().flatMap(step -> step.actions().stream())
                            .filter(timed -> timed.action() instanceof SessionSteps.Shift).count();
                    s.check(recentrings.size() >= jumps, recentrings.size() + " recentrings for " + jumps + " jumps");
                    s.check(error[0] <= 0.001, "mapping error " + error[0] + " m");
                    s.close();
                }).thenSucceed();
    }
}
