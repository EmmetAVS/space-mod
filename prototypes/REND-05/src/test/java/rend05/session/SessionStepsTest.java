package rend05.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import rend05.view.Chooser;
import rend05.view.Scenarios;

/** That the session covers what spec R4 and R6 ask for, within R6's half hour. */
class SessionStepsTest {
    private static final List<SessionSteps.Step> STEPS = SessionSteps.all();

    private static Set<Chooser.Policy> policies(Predicate<SessionSteps.Step> which) {
        return STEPS.stream().filter(which).map(SessionSteps.Step::policy).collect(Collectors.toSet());
    }

    private static void both(Predicate<SessionSteps.Step> which, String what) {
        assertEquals(Set.of(Chooser.Policy.values()), policies(which), what);
    }

    @Test
    void everyScenarioAndRunIsInIt() {
        for (String name : Scenarios.NAMES) {
            assertTrue(STEPS.stream().anyMatch(s -> s.scenario().equals(name)), name);
        }
        for (String name : List.of("slow", "edge", "pass-50", "pass-300")) {
            both(s -> s.scenario().equals(name), name);
        }
        for (String name : List.of("pass-50", "pass-300")) {
            for (boolean projected : new boolean[] {false, true}) {
                both(s -> s.scenario().equals(name) && s.projected() == projected, name + " " + projected);
            }
        }
        both(s -> s.scenario().equals("pass-50") && s.floating(), "floating");
        both(s -> s.scenario().equals("pass-50") && s.delay() == 100 && s.jitter() == 30, "delayed pass");
        both(s -> s.scenario().equals("edge") && s.delay() == 100 && s.jitter() == 30, "delayed edge");
        both(s -> s.scenario().equals("edge") && s.picture(), "picture at hand-overs");
        both(s -> s.scenario().equals("pass-300") && s.picture(), "picture of a fast pass");
    }

    @Test
    void theTwoDrawingsOfAPairDifferOnlyInPolicy() {
        for (int i = 0; i < STEPS.size(); i++) {
            if (STEPS.get(i).pair() == 1) {
                SessionSteps.Step first = STEPS.get(i);
                SessionSteps.Step second = STEPS.get(i + 1);
                assertEquals(2, second.pair(), first.slug());
                assertEquals(first.slug(), second.slug());
                assertTrue(first.policy() != second.policy(), first.slug());
            }
        }
    }

    @Test
    void itFitsInHalfAnHourEvenIfNothingIsRated() {
        double seconds = 0;
        for (SessionSteps.Step step : STEPS) {
            // Half a second between steps, the wait, the scenario, and a rating that is waited out.
            seconds += 0.5 + SessionSteps.WAIT + step.seconds() + (step.rate() ? SessionSteps.RATING_TICKS / 20.0 : 0);
        }
        System.out.printf(Locale.ROOT, "%d steps, at most %.1f minutes%n", STEPS.size(), seconds / 60);
        assertTrue(seconds <= 30 * 60);
    }
}
