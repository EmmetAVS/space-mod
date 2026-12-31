package session.client;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import session.Messages;
import session.Names;
import session.SessionMod;

/** For {@code session check --client}: loads the classes that only a client uses, in a run that opens no window. */
@EventBusSubscriber(modid = SessionMod.ID, value = Dist.CLIENT)
final class CheckClient {
    @SubscribeEvent
    static void gather(GatherDataEvent event) throws ClassNotFoundException {
        if (!Boolean.getBoolean("session.checkClient")) {
            return;
        }
        for (String name : new String[] {"SessionClient", "FrameRecorder", "Pictures", "Doer", "Windows"}) {
            Class<?> loaded = Class.forName("session.client." + name);
            loaded.getDeclaredMethods(); // links the types that its methods name
        }
        ClientValues values = new ClientValues();
        for (String property : new String[] {"session.addon.client", "session.client"}) {
            ClientSession one = Names.load(System.getProperty(property), ClientSession.class, null);
            if (one != null) {
                one.values(values);
            } else if (System.getProperty(property) != null) {
                throw new IllegalStateException(System.getProperty(property) + " cannot be used");
            }
        }
        Messages.GSON.toJson(new Messages.Aim(-1, null, false, false));
        LogUtils.getLogger().info("Session: the client classes load");
    }

    private CheckClient() {}
}
