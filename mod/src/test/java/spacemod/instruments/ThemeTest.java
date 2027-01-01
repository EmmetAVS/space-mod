package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import spacemod.instruments.Theme.Colour;

class ThemeTest {
    private static Map<String, String> file() throws IOException {
        try (var in = ThemeTest.class.getResourceAsStream("/assets/spacemod/instrument_themes/default.json")) {
            Map<String, String> values = new HashMap<>();
            var pairs = Pattern.compile("\"(\\w+)\": \"(#\\w+)\"")
                    .matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            while (pairs.find()) {
                values.put(pairs.group(1), pairs.group(2));
            }
            return values;
        }
    }

    @Test
    void theDefaultFileHoldsTheSpecsColours() throws IOException {
        Theme theme = Theme.of(file()).orElseThrow();
        List<String> table = List.of("080F19", "111E2D", "203B50", "8DE4ED", "E2EAF0", "91A5B8", "22344A",
                "365671", "83BED3", "E5AD6A", "6CC9DF", "C06F95", "7CB09E", "DDD58E", "A394DA", "C0604D",
                "D3D9DF");
        for (int i = 0; i < table.size(); i++) {
            assertEquals(0xFF000000 | Integer.parseInt(table.get(i), 16), theme.argb(Colour.values()[i]),
                    Colour.values()[i].key());
        }
        for (Colour colour : Colour.values()) {
            assertEquals(Theme.DEFAULT.argb(colour), theme.argb(colour), colour.key());
        }
        assertEquals(theme.argb(Colour.CHANNEL_8), theme.channel(7));
    }

    @Test
    void anIncompleteOrUnreadableThemeIsRefusedWhole() throws IOException {
        Map<String, String> missing = file();
        missing.remove("accent");
        assertTrue(Theme.of(missing).isEmpty());
        Map<String, String> unreadable = file();
        unreadable.put("accent", "blue");
        assertTrue(Theme.of(unreadable).isEmpty());
        assertTrue(Theme.of(Map.of()).isEmpty());
    }
}
