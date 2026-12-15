package veh01.client;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.joml.Vector3d;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import veh01.CraftEntity;
import veh01.CraftMotion;
import veh01.CraftPose;

/** Writes one row per frame to {@code veh01-logs/<label>-<player>.csv} in the game directory. */
final class FrameRecorder {
    private static final Logger LOG = LogUtils.getLogger();
    private static BufferedWriter out;
    private static Path path;

    private FrameRecorder() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("veh01rec")
                .then(literal("start").then(argument("label", StringArgumentType.word()).executes(c -> {
                    start(StringArgumentType.getString(c, "label"));
                    return 1;
                })))
                .then(literal("stop").executes(c -> {
                    stop();
                    return 1;
                })));
    }

    private static void start(String label) {
        stop();
        Minecraft game = Minecraft.getInstance();
        try {
            Path directory = game.gameDirectory.toPath().resolve("veh01-logs");
            Files.createDirectories(directory);
            path = directory.resolve(label + "-" + game.getUser().getName() + ".csv");
            out = Files.newBufferedWriter(path);
            out.write("time_ns,time_ms,partial_tick,view,own,cam_x,cam_y,cam_z,eye_x,eye_y,eye_z,crafts\n");
            say("Recording to " + path.getFileName());
        } catch (IOException e) {
            fail(e);
        }
    }

    static void stop() {
        if (out == null) {
            return;
        }
        try {
            out.close();
            say("Recording " + path.getFileName() + " written");
        } catch (IOException e) {
            LOG.error("Could not close {}", path, e);
        }
        out = null;
    }

    static void frame(DeltaTracker delta) {
        Minecraft game = Minecraft.getInstance();
        if (out != null && game.level != null && game.player != null) {
            write(game, delta.getGameTimeDeltaPartialTick(true));
        }
        CraftDrawing.endFrame();
    }

    private static void write(Minecraft game, float partialTick) {
        StringBuilder row = new StringBuilder(256);
        row.append(System.nanoTime()).append(',').append(System.currentTimeMillis()).append(',').append(partialTick);
        String view = game.options.getCameraType().isFirstPerson() ? "first"
                : game.options.getCameraType().isMirrored() ? "third_front" : "third_back";
        row.append(',').append(view);
        Camera camera = game.gameRenderer.getMainCamera();
        CraftEntity own = game.player.getVehicle() instanceof CraftEntity craft && craft.blocks() != null
                && craft.seatOf(game.player) >= 0 ? craft : null;
        if (own == null) {
            row.append(",,,,,,,");
        } else {
            Vec3 c = camera.getPosition();
            Vector3d local = own.pose(partialTick).toLocal(c.x, c.y, c.z);
            Vector3d eye = own.blocks().seatEye(own.seatOf(game.player));
            row.append(',').append(own.number());
            for (Vector3d v : new Vector3d[] {local, eye}) {
                row.append(',').append(v.x).append(',').append(v.y).append(',').append(v.z);
            }
        }
        row.append(',');
        boolean first = true;
        for (Entity entity : game.level.entitiesForRendering()) {
            if (!(entity instanceof CraftEntity craft) || craft.blocks() == null) {
                continue;
            }
            CraftPose pose = craft.pose(partialTick);
            row.append(first ? "" : "|").append(craft.number())
                    .append(':').append(pose.position().x())
                    .append(':').append(pose.position().y())
                    .append(':').append(pose.position().z())
                    .append(':').append(pose.rotation().x())
                    .append(':').append(pose.rotation().y())
                    .append(':').append(pose.rotation().z())
                    .append(':').append(pose.rotation().w())
                    .append(':').append(craft.epoch())
                    .append(':').append(craft.described() ? "s2" : "s1")
                    .append(':').append(CraftDrawing.drawnThisFrame(craft) ? 1 : 0)
                    .append(':').append(motionKind(craft.syncedMotion()));
            first = false;
        }
        try {
            out.append(row).append('\n');
        } catch (IOException e) {
            fail(e);
        }
    }

    private static String motionKind(CraftMotion motion) {
        if (motion == null) {
            return "unknown";
        }
        if (motion.rate() != 0) {
            // Named for the craft's own axis.
            Vector3d a = motion.rotation().transformInverse(new Vector3d(motion.axis()));
            String axis = Math.abs(a.x) > 0.99 ? "x" : Math.abs(a.y) > 0.99 ? "y" : Math.abs(a.z) > 0.99 ? "z" : "other";
            return String.format(Locale.ROOT, "spin_%s", axis);
        }
        return motion.velocity().lengthSquared() > 0 ? "linear" : "still";
    }

    private static void say(String message) {
        if (Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.displayClientMessage(Component.literal(message), false);
        }
    }

    private static void fail(IOException e) {
        LOG.error("Recording failed", e);
        say("Recording failed: " + e.getMessage());
        out = null;
    }
}
