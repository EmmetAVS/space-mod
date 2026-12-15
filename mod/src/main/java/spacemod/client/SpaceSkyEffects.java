package spacemod.client;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import spacemod.SpaceMod;
import spacemod.space.SpaceDimension;

/**
 * A plain black sky: no sky geometry, clouds or ground. The dimension type's fixed midnight also
 * matters, because vanilla blends the biome's time-dependent sky colour into the background.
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
}
