package tool;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** A tool that is compiled without the product, and finds a session in another mod by its name. */
@Mod("plat07tool")
@EventBusSubscriber(modid = "plat07tool")
public final class Tool {
    public interface Session {
        String describe(MinecraftServer server);
    }

    @SubscribeEvent
    static void started(ServerStartedEvent event) throws ReflectiveOperationException {
        String name = System.getProperty("plat07.session");
        if (name != null) {
            Session session = (Session) Class.forName(name).getConstructor().newInstance();
            LogUtils.getLogger().info("PLAT-07 split: {}", session.describe(event.getServer()));
        }
    }
}
