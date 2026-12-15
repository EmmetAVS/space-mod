package spacemod.craft;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import spacemod.SpaceMod;

public final class CraftEntities {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, SpaceMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<CraftEntity>> CRAFT = TYPES.register("craft",
            () -> EntityType.Builder.<CraftEntity>of(CraftEntity::new, MobCategory.MISC)
                    .sized(1, 1)
                    .clientTrackingRange(32)
                    .updateInterval(1)
                    .fireImmune()
                    .build("craft"));

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    private CraftEntities() {}
}
