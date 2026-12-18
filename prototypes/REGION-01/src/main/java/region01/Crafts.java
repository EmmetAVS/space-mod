package region01;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;

/** Looking craft up by the start of their ID, as the product's debug commands do. */
public final class Crafts {
    public static List<CraftEntity> loaded(MinecraftServer server) {
        List<CraftEntity> all = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            all.addAll(level.getEntities(CraftEntities.CRAFT.get(), craft -> !craft.isRemoved()));
        }
        return all;
    }

    public static CraftEntity find(MinecraftServer server, String prefix) {
        String wanted = prefix.toLowerCase(Locale.ROOT);
        List<CraftEntity> matches = loaded(server).stream()
                .filter(craft -> craft.craftId().toString().startsWith(wanted))
                .toList();
        if (matches.size() != 1) {
            throw new Refused(matches.size() + " loaded craft have an ID starting with " + wanted);
        }
        return matches.get(0);
    }

    private Crafts() {}
}
