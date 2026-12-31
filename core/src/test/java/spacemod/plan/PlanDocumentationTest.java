package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * R12: the page states the limits of R3, R4 and R8. Verification report R005, F11: an edit of the
 * paragraph before it took the limits of R8 with it.
 */
class PlanDocumentationTest {

    @Test
    void theLimitsOfR3R4AndR8AreStated() throws IOException {
        // Tests run in the core project directory; line breaks must not hide a phrase.
        String page = Files.readString(Path.of("..", "docs", "manoeuvre-planning.md"))
                .replaceAll("\\s+", " ");
        int from = page.indexOf("## Limits");
        int to = page.indexOf("## Cost");
        assertTrue(from >= 0 && to > from, "a section on limits, before the one on cost");
        String limits = page.substring(from, to);
        for (String phrase : List.of(
                // R3.
                "0.1 m + 4e-12", "2e-5 m/s + 4e-12",
                // R4, one phrase or more for each row and for what it then promises.
                "supported", "period scale of at least 630 s", "0.2 to 2.5 times",
                "0.01 m/s up to 1.6 times", "0.5 rad", "5 h", "0.001 to 150 m/s²", "CORE-06 R7",
                "1.1 times the propellant", "a second after the craft's state",
                "full-throttle times plus a second", "40 of its own periods", "period scale at the previous",
                "at most 100 m", "1.03", "within 1 ms",
                // R8.
                "eccentricity at most 0.75", "lowestDistance", "half", "34", "a tenth",
                "5 % + 1 m/s", "1 % + 1 m/s", "twice the craft's speed", "within 2°",
                "dearer or missing")) {
            assertTrue(limits.contains(phrase), phrase);
        }
    }
}
