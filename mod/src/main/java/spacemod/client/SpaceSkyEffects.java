package spacemod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import org.joml.Matrix4f;
import spacemod.SpaceMod;
import spacemod.space.SpaceDimension;

/**
 * A black sky with the Sun, Earth, Moon and stars drawn by {@link SkyRenderer} (REND-04); no
 * vanilla sky geometry, clouds or ground. The dimension type's fixed midnight also matters, because
 * vanilla blends the biome's time-dependent sky colour into the background.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SpaceSkyEffects extends DimensionSpecialEffects {
    private SpaceSkyEffects() {
        super(Float.NaN, false, SkyType.NONE, false, false);
    }

    @SubscribeEvent
    static void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(SpaceDimension.KEY.location(), new SpaceSkyEffects());
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
        return Vec3.ZERO;
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return false;
    }

    @Override
    public float[] getSunriseColor(float timeOfDay, float partialTicks) {
        return null;
    }

    /**
     * Replaces vanilla's sky. Returning true also skips vanilla's own checks that hide the sky, so
     * they are repeated here: fog, lava, powder snow, blindness and darkness (R8).
     */
    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelViewMatrix,
            Camera camera, Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        setupFog.run();
        if (!isFoggy && !skyHidden(camera)) {
            SkyRenderer.render(SkyState.drawn().scene(), modelViewMatrix, projectionMatrix);
        }
        return true;
    }

    private static boolean skyHidden(Camera camera) {
        FogType fluid = camera.getFluidInCamera();
        if (fluid == FogType.LAVA || fluid == FogType.POWDER_SNOW) {
            return true;
        }
        return camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
    }
}
