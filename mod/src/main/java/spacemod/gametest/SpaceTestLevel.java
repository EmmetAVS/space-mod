package spacemod.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import spacemod.SpaceMod;
import spacemod.space.SpaceDimension;

/**
 * Adds the space level to the GameTest server, which builds its world from a flat preset and
 * ignores datapack dimensions. The level is built from the mod's dimension file, as a normal
 * server would. Does nothing on any other server.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class SpaceTestLevel {
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onServerStarting(ServerStartingEvent event)
            throws IOException, ReflectiveOperationException {
        MinecraftServer server = event.getServer();
        if (!(server instanceof GameTestServer)) {
            return;
        }
        if (server.getLevel(SpaceDimension.KEY) != null) {
            throw new IllegalStateException(
                    "The GameTest server now loads datapack dimensions; remove " + SpaceTestLevel.class);
        }
        Field storage = MinecraftServer.class.getDeclaredField("storageSource");
        storage.setAccessible(true);
        ServerLevel level = new ServerLevel(
                server,
                Util.backgroundExecutor(),
                (LevelStorageSource.LevelStorageAccess) storage.get(server),
                new DerivedLevelData(
                        server.getWorldData(), server.getWorldData().overworldData()),
                SpaceDimension.KEY,
                stem(server),
                new SilentProgress(),
                false,
                BiomeManager.obfuscateSeed(server.getWorldData().worldGenOptions().seed()),
                List.of(),
                false,
                server.overworld().getRandomSequences());
        server.forgeGetWorldMap().put(SpaceDimension.KEY, level);
        server.markWorldsDirty();
    }

    private static LevelStem stem(MinecraftServer server) throws IOException {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(
                SpaceMod.MOD_ID, "dimension/space.json");
        try (Reader reader = server.getResourceManager().openAsReader(file)) {
            JsonElement json = JsonParser.parseReader(reader);
            return LevelStem.CODEC
                    .parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), json)
                    .getOrThrow();
        }
    }

    private static final class SilentProgress implements ChunkProgressListener {
        @Override
        public void updateSpawnPos(ChunkPos center) {}

        @Override
        public void onStatusChange(ChunkPos pos, ChunkStatus status) {}

        @Override
        public void start() {}

        @Override
        public void stop() {}
    }

    private SpaceTestLevel() {}
}
