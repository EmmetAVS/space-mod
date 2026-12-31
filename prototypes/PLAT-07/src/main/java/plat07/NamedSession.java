package plat07;

import net.minecraft.server.MinecraftServer;
import spacemod.universe.Universe;

/** Uses both the tool and the product. */
public final class NamedSession implements tool.Tool.Session {
    @Override
    public String describe(MinecraftServer server) {
        return "universe time " + Universe.of(server).micros();
    }
}
