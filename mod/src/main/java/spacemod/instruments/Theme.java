package spacemod.instruments;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Every colour of the instruments (UI-06 R9), as a theme file gives them. */
public final class Theme {
    public enum Colour {
        GROUND(0xFF080F19), PANEL(0xFF111E2D), SELECTED(0xFF203B50), ACCENT(0xFF8DE4ED), TEXT(0xFFE2EAF0),
        SECONDARY(0xFF91A5B8), BORDER(0xFF22344A), RING(0xFF365671), NEAR_EDGE(0xFF83BED3),
        CHANNEL_1(0xFFE5AD6A), CHANNEL_2(0xFF6CC9DF), CHANNEL_3(0xFFC06F95), CHANNEL_4(0xFF7CB09E),
        CHANNEL_5(0xFFDDD58E), CHANNEL_6(0xFFA394DA), CHANNEL_7(0xFFC0604D), CHANNEL_8(0xFFD3D9DF),
        GRID(0xFF1C2E43), AHEAD(0xFF0F1D2D), BEHIND(0xFF0A1421), UNTRACKED(0xFF6D8094),
        OWN_CRAFT(0xFFC3CFD9), LABEL_BACKING(0x9E080F19), MARKER_EDGE(0xFF05080C),
        ORBIT_PANEL(0xD6111E2D), TRACKING_PANEL(0xB8111E2D);

        private final int builtIn;

        Colour(int builtIn) {
            this.builtIn = builtIn;
        }

        /** As the file names it. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final Theme DEFAULT = builtIn();

    private final EnumMap<Colour, Integer> colours;

    private Theme(EnumMap<Colour, Integer> colours) {
        this.colours = colours;
    }

    private static Theme builtIn() {
        EnumMap<Colour, Integer> colours = new EnumMap<>(Colour.class);
        for (Colour colour : Colour.values()) {
            colours.put(colour, colour.builtIn);
        }
        return new Theme(colours);
    }

    /** From {@code #RRGGBB} or {@code #AARRGGBB} values; empty if any colour is missing or unreadable. */
    public static Optional<Theme> of(Map<String, String> values) {
        EnumMap<Colour, Integer> colours = new EnumMap<>(Colour.class);
        for (Colour colour : Colour.values()) {
            String value = values.get(colour.key());
            if (value == null || !value.matches("#([0-9A-Fa-f]{2})?[0-9A-Fa-f]{6}")) {
                return Optional.empty();
            }
            int argb = Integer.parseUnsignedInt(value.substring(1), 16);
            colours.put(colour, value.length() == 7 ? argb | 0xFF000000 : argb);
        }
        return Optional.of(new Theme(colours));
    }

    public int argb(Colour colour) {
        return colours.get(colour);
    }

    /** @param channel 0 to 7 */
    public int channel(int channel) {
        return argb(Colour.values()[Colour.CHANNEL_1.ordinal() + channel]);
    }
}
