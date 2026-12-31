package session;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;

/** What things are called in a recording: the same on the server and in every client. */
public final class Names {
    private static final AddOn ADD_ON = load(System.getProperty("session.addon"), AddOn.class, new AddOn() {});

    /** A class named in a system property, or {@code otherwise}. */
    public static <T> T load(String name, Class<T> type, T otherwise) {
        if (name == null || name.isEmpty()) {
            return otherwise;
        }
        try {
            return type.cast(Class.forName(name).getConstructor().newInstance());
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            LogUtils.getLogger().error("Session: cannot use {}", name, e);
            Out.event("error", "text", "cannot use " + name + ": " + e);
            return otherwise;
        }
    }

    static AddOn addOn() {
        return ADD_ON;
    }

    /** The add-on's name for a thing of its mod, or null. */
    public static String own(Entity entity) {
        try {
            return ADD_ON.name(entity);
        } catch (LinkageError e) {
            return null;
        }
    }

    public static String of(Entity entity) {
        String own = own(entity);
        if (own != null) {
            return own;
        }
        return entity instanceof Player player ? player.getScoreboardName()
                : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath() + "-" + entity.getId();
    }

    /** Whether a thing is recorded: players, items, what the add-on names, and the types the session chose. */
    public static boolean recorded(Entity entity, String[] types) {
        if (entity instanceof Player || entity instanceof ItemEntity) {
            return true;
        }
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        for (String wanted : types) {
            if (wanted.equals("*") || wanted.equals(type)) {
                return true;
            }
        }
        return own(entity) != null;
    }

    private Names() {}
}
