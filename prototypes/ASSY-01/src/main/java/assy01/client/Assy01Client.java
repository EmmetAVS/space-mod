package assy01.client;

import assy01.Assy01;
import assy01.CraftEntity;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/** The client half of the ASSY-01 prototype: drawing held craft. */
@Mod(value = Assy01.MOD_ID, dist = Dist.CLIENT)
public final class Assy01Client {
    public Assy01Client(IEventBus modBus) {
        // The entity draws nothing itself; CraftDrawing draws its blocks with the world's.
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(Assy01.CRAFT.get(), NoopRenderer::new));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> CraftDrawing.render(event));
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getLevel().isClientSide() && event.getEntity() instanceof CraftEntity craft) {
                CraftDrawing.forget(craft);
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> CraftDrawing.forgetAll());
    }
}
