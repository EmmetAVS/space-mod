package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** CORE-11 R7: the engine page states the cost baseline and nowhere says it is missing. */
class DocumentationTest {

    @Test
    void costThresholdIsStatedAsSet() throws IOException {
        // Tests run in the core project directory; line breaks must not hide a phrase.
        String page = Files.readString(Path.of("..", "docs", "orbit-engine.md")).replaceAll("\\s+", " ");
        assertTrue(page.contains("B = 345.9 ns"), "baseline");
        assertTrue(page.contains("518.8 ns"), "regression limit");
        assertFalse(page.contains("not yet set"), "a statement that the threshold is not set remains");
    }
}
