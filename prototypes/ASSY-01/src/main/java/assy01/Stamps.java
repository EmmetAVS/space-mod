package assy01;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** The operations whose effect a chunk's blocks already contain, saved inside the chunk itself. */
public final class Stamps {
    public static boolean has(ServerLevel level, ChunkPos chunk, String op) {
        return level.getChunk(chunk.x, chunk.z).getData(Assy01.STAMPS).contains(op);
    }

    static void add(ServerLevel level, Collection<ChunkPos> chunks, String op) {
        for (ChunkPos c : chunks) {
            LevelChunk chunk = level.getChunk(c.x, c.z);
            List<String> stamps = new ArrayList<>(chunk.getData(Assy01.STAMPS));
            stamps.add(op);
            chunk.setData(Assy01.STAMPS, stamps);
            chunk.setUnsaved(true);
        }
    }

    static void remove(ServerLevel level, Collection<ChunkPos> chunks, String op) {
        for (ChunkPos c : chunks) {
            LevelChunk chunk = level.getChunk(c.x, c.z);
            List<String> stamps = new ArrayList<>(chunk.getData(Assy01.STAMPS));
            stamps.remove(op);
            chunk.setData(Assy01.STAMPS, stamps);
            chunk.setUnsaved(true);
        }
    }

    private Stamps() {}
}
