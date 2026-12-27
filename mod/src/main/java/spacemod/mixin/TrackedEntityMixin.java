package spacemod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import spacemod.craft.CraftEntity;
import spacemod.region.Told;

/**
 * Shows a craft and whoever is aboard to a client together, and hides them together (REGION-04 R4).
 * Minecraft decides for each by its own distance, and a seat is metres from the craft's centre. Nothing
 * is sent of a rider's movement, so one whose craft the client does not have would hang still in space.
 */
@Mixin(ChunkMap.TrackedEntity.class)
abstract class TrackedEntityMixin {
    @Shadow
    @Final
    Entity entity;

    /** The craft it is aboard, or itself. */
    @Unique
    private Entity spacemod$shownWith() {
        return entity.getRootVehicle() instanceof CraftEntity craft ? craft : entity;
    }

    @WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;position()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 spacemod$whereTheCraftIs(Entity self, Operation<Vec3> position) {
        return position.call(spacemod$shownWith());
    }

    @WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;chunkPosition()Lnet/minecraft/world/level/ChunkPos;"))
    private ChunkPos spacemod$chunkOfTheCraft(Entity self, Operation<ChunkPos> chunk) {
        return chunk.call(spacemod$shownWith());
    }

    @WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/Entity;broadcastToPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"))
    private boolean spacemod$notWithoutTheCraft(Entity self, ServerPlayer player, Operation<Boolean> shown) {
        Entity with = spacemod$shownWith();
        ChunkMap.TrackedEntity craft = with == entity ? null : Told.tracked(with);
        return shown.call(self, player) && (craft == null || craft.seenBy.contains(player.connection));
    }

    @Inject(method = "updatePlayer", at = @At("TAIL"))
    private void spacemod$andWhoeverIsAboard(ServerPlayer player, CallbackInfo info) {
        if (entity instanceof CraftEntity) {
            for (Entity rider : entity.getIndirectPassengers()) {
                ChunkMap.TrackedEntity tracked = Told.tracked(rider);
                if (tracked != null) {
                    tracked.updatePlayer(player);
                }
            }
        }
    }
}
