package session.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import session.Messages;
import session.Out;
import session.Row;
import session.SessionMod;
import session.View;

/** Takes pictures of the finished frame: at once, from set places without the panel, and of the last seconds. */
@EventBusSubscriber(modid = SessionMod.ID, value = Dist.CLIENT)
final class Pictures {
    private record Reader(String name, int every, List<String> columns, ClientValues.PictureReader reader) {}

    private record Kept(double t, NativeImage image) {}

    private record Shot(String label, View view) {}

    /** Ticks and frames given to each place, for its chunks to be drawn and the camera to settle. */
    private static final int WAIT = 15;
    private static final List<Reader> READERS = new ArrayList<>();
    private static final List<String> NOW = new ArrayList<>();
    private static final ArrayDeque<Shot> ROUND = new ArrayDeque<>();
    private static final ArrayDeque<Kept> LAST = new ArrayDeque<>();
    private static Marker camera;
    private static int ticks;
    private static int frames;
    private static boolean hidden;
    private static double seconds;
    private static double every;
    private static double nextKept;
    private static TextureTarget small;

    static void take(String label) {
        NOW.add(label);
    }

    static void round(Messages.Shots shots) {
        for (View view : shots.views()) {
            ROUND.add(new Shot(shots.label() + "-" + view.name(), view));
        }
    }

    static void read(String name, int everyFrames, List<String> columns, ClientValues.PictureReader reader) {
        READERS.add(new Reader(FrameRecorder.PLAYER + "." + name, everyFrames, columns, reader));
    }

    static void keepLast(double newSeconds, int perSecond) {
        seconds = newSeconds;
        every = perSecond <= 0 ? 0 : 1.0 / perSecond;
    }

    static void mark() {
        take("mark");
        for (Kept kept; (kept = LAST.poll()) != null;) {
            write("before-mark", kept.t, kept.image);
        }
    }

    private static NativeImage picture() {
        return Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
    }

    /** Away from the thread that draws; closes the image. */
    private static void write(String label, double t, NativeImage image) {
        String name = String.format(Locale.ROOT, "%08.2f-%s-%d-%s.png", t, FrameRecorder.PLAYER, Out.step(),
                label.replaceAll("[^A-Za-z0-9._-]+", "-"));
        Path directory = Out.directory().resolve("pictures");
        Out.eventAt(t, "picture", "text", label, "file", "pictures/" + name);
        Util.ioPool().execute(() -> {
            try (image) {
                Files.createDirectories(directory);
                image.writeToFile(directory.resolve(name));
            } catch (IOException e) {
                LogUtils.getLogger().error("Session: no picture {}", name, e);
            }
        });
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        ticks++;
    }

    @SubscribeEvent
    static void before(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (ROUND.isEmpty() || camera != null || minecraft.level == null || minecraft.player == null) {
            return;
        }
        View view = ROUND.peek().view;
        Vec3 at = view.place() != null ? view.place() : minecraft.player.getEyePosition(1);
        camera = new Marker(EntityType.MARKER, minecraft.level);
        camera.moveTo(at.x, at.y, at.z, view.yaw(), view.pitch());
        camera.setOldPosAndRot();
        if (!hidden) {
            hidden = true;
            minecraft.options.hideGui = true;
        }
        minecraft.setCameraEntity(camera);
        ticks = 0;
        frames = 0;
    }

    /** An open chat or menu is not part of what the picture is of; it is back with the player's own view. */
    @SubscribeEvent
    static void screen(ScreenEvent.Render.Pre event) {
        if (camera != null) {
            event.setCanceled(true);
        }
    }

    /** From the player's own eyes the game would otherwise draw the inside of their head. */
    @SubscribeEvent
    static void player(RenderPlayerEvent.Pre event) {
        if (camera != null && !ROUND.isEmpty() && ROUND.peek().view.place() == null
                && event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void after(RenderFrameEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            ROUND.clear();
            camera = null;
            hidden = false;
            NOW.clear();
            return;
        }
        double t = Out.on() ? Out.now() : 0;
        if (camera != null) {
            if (++frames >= WAIT && ticks >= WAIT) {
                write(ROUND.poll().label, t, picture());
                camera = null;
                if (ROUND.isEmpty()) {
                    minecraft.setCameraEntity(minecraft.player);
                    minecraft.options.hideGui = false;
                    hidden = false;
                }
            }
            return; // What else is wanted waits until the player's own view is back.
        }
        if (!NOW.isEmpty()) {
            NOW.forEach(label -> write(label, t, picture()));
            NOW.clear();
        }
        if (!FrameRecorder.isOn()) {
            return;
        }
        for (Reader reader : List.copyOf(READERS)) {
            if (reader.every <= 0 || FrameRecorder.frame() % reader.every != 0) {
                continue;
            }
            List<String> columns = new ArrayList<>(List.of("frame"));
            columns.addAll(reader.columns);
            Row row = Out.rows(reader.name, columns, t);
            try (NativeImage image = picture()) {
                reader.reader.read(image, cells -> row.write(FrameRecorder.withFrame(cells)));
            } catch (RuntimeException e) {
                READERS.remove(reader);
                FrameRecorder.broken(reader.name, e);
            }
        }
        if (every > 0 && t >= nextKept) {
            nextKept = t + every;
            LAST.add(new Kept(t, quarter(minecraft.getMainRenderTarget())));
            while (LAST.peek().t < t - seconds) {
                LAST.poll().image.close();
            }
        }
    }

    /** Half as wide and half as high, made by the graphics card. */
    private static NativeImage quarter(RenderTarget main) {
        int width = Math.max(1, main.width / 2);
        int height = Math.max(1, main.height / 2);
        if (small == null || small.width != width || small.height != height) {
            if (small != null) {
                small.destroyBuffers();
            }
            small = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, small.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT,
                GL11.GL_LINEAR);
        NativeImage out = Screenshot.takeScreenshot(small);
        main.bindWrite(true);
        return out;
    }

    private Pictures() {}
}
