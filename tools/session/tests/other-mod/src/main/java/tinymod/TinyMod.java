package tinymod;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A mod with one item, to prove that the tool knows nothing of the mod it was written beside. */
@Mod("tinymod")
public final class TinyMod {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "tinymod");
    public static final java.util.function.Supplier<Item> PEBBLE =
            ITEMS.register("pebble", () -> new Item(new Item.Properties()));

    public TinyMod(IEventBus bus) {
        ITEMS.register(bus);
    }
}
