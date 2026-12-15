package veh01.client;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import veh01.CraftEntity;

/**
 * Draws nothing: craft are drawn by {@link CraftDrawing} from level render stages, because the game
 * skips an entity whose own chunk section is not compiled, however much of it is in view.
 */
final class CraftRenderer extends EntityRenderer<CraftEntity> {
    CraftRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @SuppressWarnings("deprecation")
    @Override
    public ResourceLocation getTextureLocation(CraftEntity craft) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
