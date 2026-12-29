package region04session.client;

import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.slf4j.Logger;
import region04session.SessionMod;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Vec;

/**
 * One row for every frame with where things were drawn, in {@code client-<player>-<label>.csv}. Things
 * are {@code kind:name:x:y:z}, relative to the viewer's own craft or else the viewer, so that moving a
 * whole region does not show and a thing that jumps in it does.
 */
@EventBusSubscriber(modid = SessionMod.ID, value = Dist.CLIENT)
final class FrameRecorder {
    private static final Logger LOG = LogUtils.getLogger();
    private static BufferedWriter frames;

    static void start(String label) {
        stop();
        Minecraft minecraft = Minecraft.getInstance();
        Path directory = Path.of(System.getProperty("region04.output", minecraft.gameDirectory.getPath()));
        try {
            frames = Files.newBufferedWriter(directory.resolve(
                    "client-" + minecraft.getUser().getName() + "-" + label + ".csv"));
            frames.write("nanos,riding,yaw,pitch,used_mb,things,event\n");
        } catch (IOException e) {
            fail(e);
        }
    }

    static void stop() {
        if (frames != null) {
            try {
                frames.close();
            } catch (IOException e) {
                LOG.error("Could not close a recording", e);
            }
            frames = null;
        }
    }

    private static void fail(IOException e) {
        LOG.error("Recording failed", e);
        frames = null;
    }

    static void event(String type, String details) {
        write(System.nanoTime() + ",,,,,," + type + " " + details.replace(',', ';'));
    }

    private static void write(String row) {
        if (frames != null) {
            try {
                frames.write(row + "\n");
            } catch (IOException e) {
                fail(e);
            }
        }
    }

    @SubscribeEvent
    static void frame(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (frames == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || minecraft.level == null
                || minecraft.player == null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        CraftEntity own = minecraft.player.getVehicle() instanceof CraftEntity craft ? craft : null;
        Vec3 from = own != null ? drawn(own, partial) : minecraft.player.getPosition(partial);
        StringBuilder things = new StringBuilder();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity == own || entity == minecraft.player) {
                continue;
            }
            String name = switch (entity) {
                case CraftEntity craft -> "craft:" + craft.craftId().toString().substring(0, 8);
                case Player player -> "player:" + player.getScoreboardName();
                case ItemEntity item -> "item:" + item.getId();
                default -> null;
            };
            if (name != null) {
                Vec3 at = drawn(entity, partial).subtract(from);
                things.append(things.isEmpty() ? "" : "|")
                        .append(String.format(Locale.ROOT, "%s:%.4f:%.4f:%.4f", name, at.x, at.y, at.z));
            }
        }
        Runtime runtime = Runtime.getRuntime();
        write(System.nanoTime() + "," + (own == null ? 0 : 1) + "," + minecraft.player.getYRot() + ","
                + minecraft.player.getXRot() + "," + (runtime.totalMemory() - runtime.freeMemory()) / 1_000_000 + ","
                + things + ",");
    }

    private static Vec3 drawn(Entity entity, float partial) {
        if (entity instanceof CraftEntity craft) {
            Vec at = craft.pose(partial).position();
            return new Vec3(at.x(), at.y(), at.z());
        }
        return entity.getPosition(partial);
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }

    private FrameRecorder() {}
}
