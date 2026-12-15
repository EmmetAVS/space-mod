package spacemod.client.craft;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;

/** Registers a renderer that draws nothing; {@link CraftDrawing} draws the craft. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class CraftClient {
    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(CraftEntities.CRAFT.get(), NoRenderer::new);
    }

    /**
     * Craft are drawn from level render stages instead, because the game skips an entity whose own
     * chunk section is not compiled, however much of it is in view.
     */
    private static final class NoRenderer extends EntityRenderer<CraftEntity> {
        NoRenderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @SuppressWarnings("deprecation")
        @Override
        public ResourceLocation getTextureLocation(CraftEntity craft) {
            return TextureAtlas.LOCATION_BLOCKS;
        }
    }

    private CraftClient() {}
}
