package world01.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;

/** Takes the pictures of the view at 3 km by itself: a name from the server starts one round of them. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class Pictures {
    private record Shot(String name, float yaw, float pitch, boolean craft) {}

    /** Relative to the craft, which is level: pitch 90 is straight down. */
    private static final List<Shot> SHOTS = List.of(new Shot("down", 0, 90, false), new Shot("slope", 0, 45, false),
            new Shot("horizon", 0, 0, false), new Shot("up", 0, -90, false), new Shot("cabin", 30, 15, true));
    /** Frames given to each look before it is taken. */
    private static final int FRAMES = 40;
    private static final Logger LOG = LogUtils.getLogger();
    private static String round = "";
    private static int frames;

    static void round(String name) {
        if (!name.equals(round)) {
            round = name;
            frames = 0;
        }
    }

    private static Shot shot() {
        int index = frames / FRAMES;
        return round.isEmpty() || index >= SHOTS.size() ? null : SHOTS.get(index);
    }

    /** Space as the product draws it, for the pictures of it: the round {@code space-...} until the next. */
    static boolean plainSky() {
        return round.startsWith("space-");
    }

    public static boolean hidesCraft() {
        Shot shot = shot();
        return shot != null && !shot.craft;
    }

    @SubscribeEvent
    static void before(RenderFrameEvent.Pre event) {
        Shot shot = shot();
        LocalPlayer player = Minecraft.getInstance().player;
        if (shot == null || player == null) {
            return;
        }
        Minecraft.getInstance().options.hideGui = true;
        player.setYRot(shot.yaw);
        player.setXRot(shot.pitch);
        player.yRotO = shot.yaw;
        player.xRotO = shot.pitch;
        player.setYHeadRot(shot.yaw);
        player.yHeadRotO = shot.yaw;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void after(RenderFrameEvent.Post event) {
        Shot shot = shot();
        if (shot == null || Minecraft.getInstance().player == null) {
            return;
        }
        if (frames % FRAMES == FRAMES - 1) {
            String output = System.getProperty("world01.output");
            if (output != null) {
                try (NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
                    Path directory = Files.createDirectories(Path.of(output, "pictures"));
                    image.writeToFile(directory.resolve(round + "-" + shot.name + ".png"));
                } catch (IOException e) {
                    LOG.error("No picture {}", shot, e);
                }
            }
        }
        frames++;
        if (shot() == null) {
            Minecraft.getInstance().options.hideGui = false;
        }
    }

    private Pictures() {}
}
