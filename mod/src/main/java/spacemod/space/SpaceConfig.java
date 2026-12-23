package spacemod.space;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.ModConfigSpec;

/** The server configuration; NeoForge sends it to joining clients, which predict motion. */
public final class SpaceConfig {
    public static final ModConfigSpec SPEC;
    /** Entity type IDs, or {@code modid:*}, that behave in space as they would elsewhere. */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> LEAVE_ALONE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        LEAVE_ALONE = builder
                .comment("Entity types that the space dimension does not make weightless:",
                        "an ID (\"examplemod:drone\") or every type of one mod (\"examplemod:*\").")
                .defineListAllowEmpty(
                        "leaveAlone", List.of(), () -> "", entry -> entry instanceof String);
        SPEC = builder.build();
    }

    // Asked for every entity every tick, so the list is parsed once per value the file holds.
    private static volatile Parsed parsed = new Parsed(List.of(), Set.of());

    private record Parsed(List<? extends String> source, Set<String> entries) {}

    static boolean leftAlone(EntityType<?> type) {
        if (!SPEC.isLoaded()) {
            return false;
        }
        List<? extends String> source = LEAVE_ALONE.get();
        Parsed current = parsed;
        if (current.source() != source) {
            current = new Parsed(source, new HashSet<>(source));
            parsed = current;
        }
        if (current.entries().isEmpty()) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(type);
        return current.entries().contains(id.toString())
                || current.entries().contains(id.getNamespace() + ":*");
    }

    private SpaceConfig() {}
}
