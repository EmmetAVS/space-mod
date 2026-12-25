package assy01.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Saving only the chunks an operation touched. */
@Mixin(ChunkMap.class)
public interface ChunkMapInvoker {
    @Invoker("save")
    boolean assy01$save(ChunkAccess chunk);
}
