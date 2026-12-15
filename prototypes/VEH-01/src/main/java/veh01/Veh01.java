package veh01;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Prototype code for roadmap node VEH-01. It is evidence for a report, not part of the product. */
@Mod(Veh01.MOD_ID)
public final class Veh01 {
    public static final String MOD_ID = "veh01";

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<CraftEntity>> CRAFT = ENTITIES.register("craft",
            () -> EntityType.Builder.<CraftEntity>of(CraftEntity::new, MobCategory.MISC)
                    .sized(1, 1)
                    .clientTrackingRange(32)
                    .updateInterval(1)
                    .fireImmune()
                    .build("craft"));

    public Veh01(IEventBus modBus) {
        ENTITIES.register(modBus);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> CraftCommands.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre event) -> PerfMeter.start());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> PerfMeter.end(event.getServer()));
        // A lone rider's vehicle would otherwise be saved into their player data and leave the world.
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> unseat(event.getEntity()));
    }

    private static void unseat(Player player) {
        if (player.getVehicle() instanceof CraftEntity) {
            player.stopRiding();
        }
    }
}
