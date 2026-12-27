package assy01.mixin;

import assy01.Aboard;
import assy01.CraftEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The game sends an entity to those who can see where it is. A craft is as large as its blocks: whoever is
 * near any of them must have it, or cannot stand on it (R13), however far its centre is.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin {
    @Shadow
    @Final
    Entity entity;

    @ModifyVariable(method = "updatePlayer", at = @At("STORE"), ordinal = 0)
    private boolean assy01$whoeverIsNear(boolean seen, ServerPlayer player) {
        return seen || entity instanceof CraftEntity craft && Aboard.near(craft.position(), craft.reach(), player);
    }
}
