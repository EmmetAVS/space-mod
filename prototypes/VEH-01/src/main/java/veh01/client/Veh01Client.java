package veh01.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import veh01.CraftEntity;
import veh01.Veh01;

/** The client half of the VEH-01 prototype: drawing, cameras and recording. */
@Mod(value = Veh01.MOD_ID, dist = Dist.CLIENT)
public final class Veh01Client {
    public Veh01Client(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(Veh01.CRAFT.get(), CraftRenderer::new));

        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> CraftDrawing.render(event));
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeCameraAngles event) -> CameraHandlers.angles(event));
        NeoForge.EVENT_BUS.addListener((CalculateDetachedCameraDistanceEvent event) -> CameraHandlers.distance(event));
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov event) -> CameraHandlers.centreExterior(event));
        NeoForge.EVENT_BUS.addListener((RenderLivingEvent.Pre<?, ?> event) -> CameraHandlers.tiltRider(event));
        NeoForge.EVENT_BUS.addListener((RenderLivingEvent.Post<?, ?> event) -> CameraHandlers.restoreRider(event));
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
                FrameRecorder.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) ->
                FrameRecorder.frame(event.getPartialTick()));
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getLevel().isClientSide() && event.getEntity() instanceof CraftEntity craft) {
                CraftDrawing.forget(craft);
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            CraftDrawing.forgetAll();
            FrameRecorder.stop();
        });
    }
}
