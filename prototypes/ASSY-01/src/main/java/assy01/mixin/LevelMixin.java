package assy01.mixin;

import assy01.Walls;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

/** Held crafts among what a level says entities collide with: the game asks it for every move of a player. */
@Mixin(Level.class)
abstract class LevelMixin implements EntityGetter {
    @Override
    public List<VoxelShape> getEntityCollisions(Entity entity, AABB box) {
        return Walls.with((Level) (Object) this, entity, box, EntityGetter.super.getEntityCollisions(entity, box));
    }
}
