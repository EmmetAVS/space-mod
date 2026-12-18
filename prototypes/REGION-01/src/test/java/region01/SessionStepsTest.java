package region01;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import region01.math.Scenarios;
import region01.session.SessionSteps;
import region01.session.SessionSteps.Step;
import region01.session.SessionSteps.Timed;

/** The session's step list against what spec R5 says it covers. */
class SessionStepsTest {
    private static final List<Step> STEPS = SessionSteps.all();

    private static boolean has(Step step, Class<? extends SessionSteps.Action> type) {
        return step.actions().stream().anyMatch(t -> type.isInstance(t.action()));
    }

    @Test
    void everyStepIsComplete() {
        Set<String> slugs = new HashSet<>();
        for (Step step : STEPS) {
            assertTrue(slugs.add(step.slug()), step.slug() + " twice");
            assertFalse(step.title().isBlank() || step.watch().isBlank(), step.slug());
            assertTrue(Scenarios.NAMES.contains(step.scenario()), step.slug());
            assertTrue(step.seconds() > 0, step.slug());
            double before = 0;
            for (Timed timed : step.actions()) {
                assertTrue(timed.at() >= before && timed.at() < step.seconds(), step.slug() + " " + timed);
                before = timed.at();
            }
        }
    }

    @Test
    void theWholeSessionFitsInAnHour() {
        // Set-up and rating take under 20 s a step.
        double seconds = STEPS.stream().mapToDouble(s -> s.seconds() + 20).sum();
        assertTrue(seconds <= 3600, seconds + " s");
    }

    @Test
    void coversTheScenarios() {
        for (String scenario : Scenarios.NAMES) {
            assertTrue(STEPS.stream().anyMatch(s -> s.scenario().equals(scenario)), scenario);
        }
        for (double speed : new double[] {1, 10, 100}) {
            assertTrue(STEPS.stream().anyMatch(s -> !has(s, SessionSteps.Float.class)
                    && !has(s, SessionSteps.Follow.class) && kicks(s, speed)), speed + " m/s");
        }
        assertTrue(STEPS.stream().anyMatch(s -> has(s, SessionSteps.Follow.class) && has(s, SessionSteps.Kick.class)));
        assertTrue(STEPS.stream().anyMatch(s -> has(s, SessionSteps.Float.class) && has(s, SessionSteps.Sit.class)));
    }

    private static boolean kicks(Step step, double speed) {
        return step.actions().stream()
                .anyMatch(t -> t.action() instanceof SessionSteps.Kick kick && Math.abs(kick.x()) == speed);
    }

    @Test
    void coversEveryRecentringMethodSeatedAndFloating() {
        for (boolean floating : new boolean[] {false, true}) {
            for (boolean coordinated : new boolean[] {false, true}) {
                for (int size : SessionSteps.SIZES) {
                    assertTrue(STEPS.stream().anyMatch(s -> has(s, SessionSteps.Float.class) == floating
                            && s.actions().stream().anyMatch(t -> t.action() instanceof SessionSteps.Shift shift
                                    && shift.coordinated() == coordinated && Math.abs(shift.x()) == size)),
                            size + " coordinated=" + coordinated + " floating=" + floating);
                }
            }
            assertTrue(STEPS.stream().anyMatch(
                    s -> has(s, SessionSteps.Float.class) == floating && has(s, SessionSteps.DriftBack.class)));
        }
    }

    @Test
    void coversTheDelayAndTheSprints() {
        Step delayed = STEPS.stream().filter(s -> has(s, SessionSteps.Delay.class)).findFirst().orElseThrow();
        assertTrue(has(delayed, SessionSteps.Shift.class) && has(delayed, SessionSteps.Auto.class));
        assertEquals("pair", delayed.scenario());
        for (String slug : new String[] {"drift", "cross", "auto-sprint"}) {
            assertTrue(has(STEPS.stream().filter(s -> s.slug().equals(slug)).findFirst().orElseThrow(),
                    SessionSteps.Sprint.class), slug);
        }
    }
}
