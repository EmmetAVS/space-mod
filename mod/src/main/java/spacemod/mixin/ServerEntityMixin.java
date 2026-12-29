package spacemod.mixin;

import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.region.Told;

/** Remembers where the tracker last looked, also when it had nothing to send (REGION-04 R4). */
@Mixin(ServerEntity.class)
abstract class ServerEntityMixin implements Told {
    @Shadow
    @Final
    private Entity entity;

    @Shadow
    @Final
    private VecDeltaCodec positionCodec;

    @Unique
    private Vec3 spacemod$looked;

    @Inject(method = "sendChanges", at = @At("HEAD"))
    private void spacemod$look(CallbackInfo info) {
        spacemod$looked = entity.trackingPosition();
    }

    @Override
    public Vec3 spacemod$looked() {
        return spacemod$looked == null ? positionCodec.getBase() : spacemod$looked;
    }

    @Override
    public void spacemod$tell(Vec3 at) {
        positionCodec.setBase(at);
        spacemod$looked = at;
    }
}
