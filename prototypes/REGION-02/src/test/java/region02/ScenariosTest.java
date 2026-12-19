package region02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import region02.math.DecisionSimulator;
import region02.math.Scenarios;
import region02.math.Thresholds;

/** Each R5 scenario merges and splits as it intends. */
class ScenariosTest {
    private static DecisionSimulator.Outcome run(String name, boolean projected) {
        DecisionSimulator.Outcome outcome = DecisionSimulator.run(Scenarios.of(name),
                Thresholds.DEFAULT.withProjected(projected), 0);
        System.out.println(name + " projected=" + projected + " " + outcome);
        return outcome;
    }

    @Test
    void approachMergesOnceAndSplitsOncePassingClose() {
        DecisionSimulator.Outcome o = run("approach", false);
        assertEquals("MS", o.pattern());
        assertTrue(o.closest() >= 20 && o.closest() <= 50, "closest " + o.closest());
        assertEquals("MS", run("approach", true).pattern());
    }

    @Test
    void oscillateStaysMerged() {
        assertEquals("M", run("oscillate", false).pattern());
    }

    @Test
    void theWideOscillationMergesAndSplitsEveryTime() {
        assertEquals("MSMSMS", run("oscillate-wide", false).pattern());
    }

    @Test
    void rejoinMergesSplitsAndMergesAgain() {
        // The two start within the merge thresholds, so the first merge is at once.
        assertEquals("MSM", run("rejoin", false).pattern());
        assertEquals("MSM", run("rejoin-through", false).pattern());
    }

    @Test
    void theSwarmBecomesOneRegionWithTwoMergesInOneTick() {
        DecisionSimulator.Outcome o = run("swarm", false);
        assertEquals(List.of(List.of(0, 1, 2, 3)), o.regions());
        assertEquals(3, o.count("merge"));
        assertEquals(0, o.count("split"));
        long first = o.events().get(0).tick();
        assertTrue(o.events().stream().filter(e -> e.tick() == first).count() >= 2, "one merge per tick");
        assertTrue(o.events().get(o.events().size() - 1).seconds() <= 65);
    }

    @Test
    void theChainMergesThroughItsMiddleAndSplitsWhenItLeaves() {
        DecisionSimulator.Outcome o = run("chain", false);
        assertEquals(2, o.count("merge"));
        assertEquals(2, o.count("split"));
        assertEquals(3, o.regions().size());
        assertTrue(o.extent() > 320, "A and C were never beyond the split threshold in one region");
    }

    @Test
    void theFlybyMergesOnlyWithTheCriterionOff() {
        assertEquals("MS", run("flyby", false).pattern());
        assertEquals("", run("flyby", true).pattern());
    }

    @Test
    void theScriptedDepartureSplitsAndReturns() {
        assertEquals("MSM", run("depart-scripted", false).pattern());
    }
}
