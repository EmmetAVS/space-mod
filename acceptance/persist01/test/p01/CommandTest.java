package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** R6: record, list, prefixes, permission and refusals. */
class CommandTest {

    @Test
    void recordAndListFormAndRefusals() {
        try (Server s = Server.start(Env.freshDir("commands"))) {
            Game g = new Game(s);
            List<String> crafts = new ArrayList<>();
            // Seventeen craft: at least two IDs begin with the same character.
            for (int i = 0; i < 17; i++) {
                crafts.add(g.spawn(8 + 2 * (i % 4), 100 + 8 * i, 8, i));
            }
            g.assertListed(crafts);
            String c = crafts.get(0);
            g.join("Alice");

            Rec plain = g.record(c);
            assertEquals(c, plain.id());
            assertFalse(plain.orbiting());
            assertEquals("none", plain.values().get("absent"));
            assertEquals(200.0, plain.fuel(), 0.0);
            assertFalse(plain.infiniteFuel());
            assertArrayEquals(new double[] {8, 100, 8}, plain.position(), 0.0);
            g.orbit(c, "earth circular 400");
            Rec orbiting = g.record(Game.shortId(c));
            assertEquals(c, orbiting.id(), "a prefix names it");
            assertFalse(orbiting.accuracyLost());
            assertTrue(orbiting.stateGuaranteed());
            Coast.assertCoasting(orbiting.anchor(), orbiting);
            double r = 6_371_008.8 + 400_000;
            assertEquals(r, orbiting.anchorState()[0], 5000);
            assertTrue(orbiting.time() >= orbiting.anchorTime());

            Map<Character, Integer> first = new HashMap<>();
            crafts.forEach(id -> first.merge(id.charAt(0), 1, Integer::sum));
            char shared = first.entrySet().stream().filter(e -> e.getValue() > 1).findFirst().orElseThrow().getKey();
            for (String command : List.of("record " + shared, "remove " + shared,
                    "orbit " + shared + " earth circular 500", "record 00000000-0000-0000-0000-000000000000",
                    "record zzzz", "remove zzzz", "orbit zzzz clear", "set " + shared + " fuel 5",
                    "set " + shared + " infinite-fuel on", "set zzzz fuel full")) {
                Server.Result result = s.run("spacemod craft " + command);
                assertFalse(result.success(), "should be refused: " + command);
                assertFalse(result.text().isBlank(), "a refusal says why: " + command);
            }
            g.assertListed(crafts);

            // Level 2 is needed.
            List<String> before = g.list();
            for (String command : List.of("list", "record " + c, "remove " + c, "orbit " + c + " clear",
                    "orbit " + c + " moon circular 100", "spawn", "move " + c + " 1 0 0", "set " + c + " fuel 5",
                    "set " + c + " infinite-fuel on")) {
                Server.Result result = s.runAs("Alice", "spacemod craft " + command);
                assertFalse(result.success(), "a player without permission: " + command);
                assertFalse(result.text().contains(Game.shortId(c)) && result.text().contains("rotation="),
                        "no record for a player without permission");
            }
            g.assertListed(crafts);
            assertEquals("spacemod:earth", g.record(c).body());
            for (String id : crafts) {
                assertEquals(200.0, g.record(id).fuel(), 0.0, "a refused set changes nothing");
                assertFalse(g.record(id).infiniteFuel(), "a refused set changes nothing");
            }
            s.ok("op Alice");
            assertTrue(s.runAs("Alice", "spacemod craft record " + c).success());
            assertTrue(s.runAs("Alice", "spacemod craft list").success());
            assertEquals(before.size(), g.list().size());
            s.stop();
        }
    }
}
