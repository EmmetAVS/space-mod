package rend05.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.slf4j.Logger;
import region02.RegionLog;
import rend05.view.FramePlan;
import rend05.view.PatchCounter;
import spacemod.SpaceMod;
import spacemod.client.craft.CraftDrawing;
import spacemod.clock.ClockSync;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/**
 * What each frame drew, how and where (spec R6), and in the picture-check steps what the finished
 * picture shows of the watched craft. Written when {@code rend05.output} names a directory.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class Recorder {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int MOST_IMAGES = 60;

    private static PrintWriter frames;
    private static PrintWriter draws;
    private static PrintWriter pictures;
    private static boolean failed;
    private static long frame;
    private static long flushed;
    private static int images;
    private static int imagedStep = -1;
    private static int lastPatches = 1;
    private static String lastSource = "";
    /** The design's solid blocks' corners: what bounds its picture. */
    private static List<Vec> corners;

    private static PrintWriter open(Path directory, String name, String header) throws IOException {
        Path path = directory.resolve(name);
        boolean fresh = !Files.exists(path);
        PrintWriter out = new PrintWriter(Files.newBufferedWriter(path, StandardOpenOption.CREATE,
                StandardOpenOption.APPEND));
        if (fresh) {
            out.println(header);
        }
        return out;
    }

    private static boolean ready() {
        String output = System.getProperty("rend05.output");
        if (output == null || failed) {
            return false;
        }
        if (frames == null) {
            try {
                Path directory = Path.of(output);
                Files.createDirectories(directory);
                frames = open(directory, "client-frames.csv", "wall_us,frame,step,display_us,clock_us,policy,marking,"
                        + "frame_seq,cam_x,cam_y,cam_z,yaw,pitch,player_x,player_y,player_z,own,seat,first_person,"
                        + "eye_error,draw_ns,width,height,pixels_per_radian,entities");
                draws = open(directory, "client-draws.csv", "wall_us,frame,craft,source,x,y,z,distance,scale,"
                        + "hull_share,hidden,in_view");
                pictures = open(directory, "client-picture.csv", "wall_us,frame,step,craft,source,hull_share,width,"
                        + "height,pred_left,pred_top,pred_right,pred_bottom,patches,clip");
            } catch (IOException e) {
                LOG.error("No recording", e);
                failed = true;
                return false;
            }
        }
        return true;
    }

    @SubscribeEvent
    static void afterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientCraft.Picture picture = ClientCraft.picture();
        long drawNanos = CraftDrawing.takeDrawNanos();
        if (player == null || picture == null || !ready()) {
            return;
        }
        long wall = RegionLog.wallMicros();
        frame++;
        int step = SessionHud.stepNumber();
        Camera camera = event.getCamera();
        var at = camera.getPosition();
        String own = "";
        int seat = -1;
        String eyeError = "";
        boolean firstPerson = !camera.isDetached();
        if (player.getVehicle() instanceof CraftEntity craft) {
            own = craft.craftId().toString();
            seat = craft.seatOf(player);
            if (seat >= 0 && firstPerson) {
                CraftPose pose = craft.pose((float) camera.getPartialTickTime());
                eyeError = Double.toString(new Vec(at.x, at.y, at.z).sub(pose.toWorld(CraftDesign.eye(seat))).length());
            }
        }
        ClockSync clock = ClockSync.received();
        var target = minecraft.getMainRenderTarget();
        frames.println(String.join(",", Long.toString(wall), Long.toString(frame), Integer.toString(step),
                Long.toString(picture.displayTime()), Long.toString(clock == null ? 0 : clock.micros()),
                ClientCraft.policy().name(), ClientCraft.control().picture() ? "1" : "0",
                Integer.toString(ClientCraft.frameSequence()), Double.toString(at.x), Double.toString(at.y),
                Double.toString(at.z), Float.toString(camera.getYRot()), Float.toString(camera.getXRot()),
                Double.toString(player.getX()), Double.toString(player.getY()), Double.toString(player.getZ()), own,
                Integer.toString(seat), firstPerson ? "1" : "0", eyeError, Long.toString(drawNanos),
                Integer.toString(target.width), Integer.toString(target.height),
                Double.toString(CraftDrawing.pixelsPerRadian(event.getProjectionMatrix())),
                String.join(" ", picture.entities().keySet().stream().map(UUID::toString).toList())));
        for (FramePlan.Drawn drawn : picture.drawn()) {
            Vec c = drawn.centre();
            draws.println(String.join(",", Long.toString(wall), Long.toString(frame), drawn.id().toString(),
                    drawn.source().name(), Double.toString(c.x()), Double.toString(c.y()), Double.toString(c.z()),
                    Double.toString(drawn.distance()), Double.toString(drawn.scale()),
                    Double.toString(drawn.hullShare()), drawn.hidden() ? "1" : "0",
                    picture.inView().contains(drawn.id()) ? "1" : "0"));
        }
        if (ClientCraft.control().picture()) {
            check(event, picture, wall, step);
        }
        if (wall - flushed > 2_000_000) {
            flushed = wall;
            flush();
        }
    }

    /** Counts the separate marked things in the finished picture, and bounds where the craft should be. */
    private static void check(RenderLevelStageEvent event, ClientCraft.Picture picture, long wall, int step) {
        UUID watch = ClientCraft.control().watch().orElse(null);
        if (watch == null) {
            return;
        }
        FramePlan.Drawn drawn = picture.drawn().stream().filter(d -> d.id().equals(watch)).findFirst().orElse(null);
        try (NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            int width = image.getWidth();
            int height = image.getHeight();
            List<PatchCounter.Patch> patches = PatchCounter.find(width, height, (x, y) -> {
                int abgr = image.getPixelRGBA(x, y);
                return PatchCounter.magenta(abgr & 0xFF, abgr >> 8 & 0xFF, abgr >> 16 & 0xFF);
            });
            double[] predicted = drawn == null || drawn.hidden() ? null : predict(event, drawn, width, height);
            StringBuilder found = new StringBuilder();
            for (PatchCounter.Patch p : patches) {
                found.append(found.isEmpty() ? "" : ";").append(p.x()).append(' ').append(p.y()).append(' ')
                        .append(p.pixels()).append(' ').append(p.left()).append(' ').append(p.top()).append(' ')
                        .append(p.right()).append(' ').append(p.bottom());
            }
            String source = drawn == null ? "" : drawn.source().name();
            pictures.println(String.join(",", Long.toString(wall), Long.toString(frame), Integer.toString(step),
                    watch.toString(), source, drawn == null ? "" : Double.toString(drawn.hullShare()),
                    Integer.toString(width), Integer.toString(height),
                    predicted == null ? ",,," : predicted[0] + "," + predicted[1] + "," + predicted[2] + ","
                            + predicted[3],
                    found.toString(), clip(event)));
            // Keeps a picture of each step's first sight, of each change of representation and of each
            // change in how many patches there are.
            boolean changed = step != imagedStep && patches.size() > 0 || patches.size() != lastPatches
                    || !source.equals(lastSource);
            if (changed && images < MOST_IMAGES) {
                images++;
                imagedStep = step;
                image.writeToFile(Path.of(System.getProperty("rend05.output"),
                        "picture-step" + step + "-frame" + frame + ".png"));
            }
            lastPatches = patches.size();
            lastSource = source;
        } catch (IOException e) {
            LOG.error("No picture kept", e);
        }
    }

    /** The screen rectangle of the craft's solid blocks, or of its point; null if behind the eye. */
    private static double[] predict(RenderLevelStageEvent event, FramePlan.Drawn drawn, int width, int height) {
        if (corners == null) {
            Set<Vec> all = new LinkedHashSet<>();
            for (int x = 0; x < CraftDesign.WIDTH; x++) {
                for (int y = 0; y < CraftDesign.HEIGHT; y++) {
                    for (int z = 0; z < CraftDesign.LENGTH; z++) {
                        CraftDesign.Kind kind = CraftDesign.at(x, y, z);
                        if (kind == CraftDesign.Kind.AIR || kind == CraftDesign.Kind.GLASS) {
                            continue;
                        }
                        for (int corner = 0; corner < 8; corner++) {
                            all.add(new Vec(x + (corner & 1), y + (corner >> 1 & 1), z + (corner >> 2 & 1)));
                        }
                    }
                }
            }
            corners = new ArrayList<>(all);
        }
        var camera = event.getCamera().getPosition();
        Vec from = drawn.centre().sub(new Vec(camera.x, camera.y, camera.z));
        Matrix4f clip = clipMatrix(event);
        Quat q = drawn.rotation();
        double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        List<Vec> points = drawn.hullShare() > 0 ? corners : List.of(CraftDesign.CENTRE);
        for (Vec corner : points) {
            Vec p = from.add(q.apply(corner.sub(CraftDesign.CENTRE))).scale(drawn.scale());
            Vector4f v = clip.transform(new Vector4f((float) p.x(), (float) p.y(), (float) p.z(), 1));
            if (v.w <= 0) {
                return null;
            }
            double x = (v.x / v.w + 1) / 2 * width;
            double y = (1 - v.y / v.w) / 2 * height;
            box[0] = Math.min(box[0], x);
            box[1] = Math.min(box[1], y);
            box[2] = Math.max(box[2], x);
            box[3] = Math.max(box[3], y);
        }
        return box;
    }

    /** From camera-relative coordinates to clip coordinates. */
    private static Matrix4f clipMatrix(RenderLevelStageEvent event) {
        return new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
    }

    /** That matrix's sixteen numbers, column by column: the analysis projects the truth with it. */
    private static String clip(RenderLevelStageEvent event) {
        float[] m = clipMatrix(event).get(new float[16]);
        StringBuilder out = new StringBuilder();
        for (float value : m) {
            out.append(out.isEmpty() ? "" : " ").append(value);
        }
        return out.toString();
    }

    private static void flush() {
        if (frames != null) {
            frames.flush();
            draws.flush();
            pictures.flush();
        }
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        flush();
    }

    private Recorder() {}
}
