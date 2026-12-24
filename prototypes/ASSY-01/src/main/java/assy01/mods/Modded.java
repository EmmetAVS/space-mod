package assy01.mods;

import assy01.Contents;
import assy01.Fit;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * What a tested mod keeps outside its blocks, moved through the mod's own public methods, called without
 * a compile-time dependency. Each mod's part does nothing when the mod is absent.
 */
public final class Modded {
    /** Reasons to refuse that only a mod knows of: a part of its multi-block without the rest. */
    public static void refusals(ServerLevel level, Set<BlockPos> chosen, Set<String> into) {}

    /** Before the record is written: may refuse by throwing. */
    public static void check(ServerLevel level, Contents contents) {}

    public static void assembled(ServerLevel level, Contents contents, int craft) {}

    public static void placed(ServerLevel level, Contents original, Fit.Plan plan, int craft) {}

    public static void placed(ServerLevel level, Contents original, Contents placing, int craft) {}

    private Modded() {}
}
