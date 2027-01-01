package spacemod.client;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import java.io.Reader;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.Logger;
import spacemod.InstrumentConfig;
import spacemod.SpaceMod;
import spacemod.instruments.Theme;

/** The theme that the setting names, read from resource packs and read again when they reload. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
final class Themes {
    private static final Logger LOG = LogUtils.getLogger();

    private static String loadedName;
    private static Theme loaded;

    static Theme current() {
        String name = InstrumentConfig.THEME.get();
        if (loaded == null || !name.equals(loadedName)) {
            loadedName = name;
            loaded = load(name);
        }
        return loaded;
    }

    private static Theme load(String name) {
        try {
            ResourceLocation id = ResourceLocation.parse(name);
            ResourceLocation file = ResourceLocation.fromNamespaceAndPath(id.getNamespace(),
                    "instrument_themes/" + id.getPath() + ".json");
            try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
                @SuppressWarnings("unchecked")
                Map<String, String> values = new Gson().fromJson(reader, Map.class);
                return Theme.of(values).orElseThrow(() -> new IllegalArgumentException("incomplete or unreadable"));
            }
        } catch (Exception e) {
            LOG.warn("Instrument theme {} is not usable, using the default: {}", name, e.toString());
            return Theme.DEFAULT;
        }
    }

    @SubscribeEvent
    static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> loaded = null);
    }

    private Themes() {}
}
