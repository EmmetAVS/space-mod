package spacemod;

import net.neoforged.neoforge.common.ModConfigSpec;
import spacemod.instruments.PanelSize;

/** A player's own settings for the instruments (UI-06). Loads no client classes. */
public final class InstrumentConfig {
    public static final ModConfigSpec.ConfigValue<String> THEME;
    public static final ModConfigSpec.EnumValue<PanelSize> SIZE;
    public static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        THEME = builder.comment("Instrument colours: the file instrument_themes/<name>.json of a resource pack")
                .define("theme", "spacemod:default");
        SIZE = builder.comment("Size of the in-flight panels").defineEnum("instrumentSize", PanelSize.COMPACT);
        SPEC = builder.build();
    }

    private InstrumentConfig() {}
}
