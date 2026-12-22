package region02.client;

import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.slf4j.Logger;
import region02.RegionLog;
import spacemod.SpaceMod;
import spacemod.clock.ClockSync;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;
import spacemod.sky.DisplayClock;

/**
 * One row per rendered frame with what was drawn, in {@code client-<player>-<label>.csv}, and one row
 * per event in {@code client-<player>-<label>-events.csv}.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class RegionRecorder {
    private static final Logger LOG = LogUtils.getLogger();
    static final String HEADER = "wall_us,display_us,partial,first_person,cam_x,cam_y,cam_z,own,seat,"
            + "eye_x,eye_y,eye_z,crafts,players,"
            // The player's own look and its previous tick's (what a frame blends), the camera's, whether
            // the player rides, and whether this window has the focus.
            + "p_yaw,p_yaw_old,p_pitch,p_pitch_old,cam_yaw,cam_pitch,riding,focused,"
            // The craft the player rides: its rotation at the start and at the end of the tick that
            // a frame blends (x y z w each), as the camera is given them.
            + "rot0_x,rot0_y,rot0_z,rot0_w,rot1_x,rot1_y,rot1_z,rot1_w";
    // The product keeps its display clock to itself; this one is fed and ticked the same way.
    private static final DisplayClock CLOCK = new DisplayClock();
    private static final Map<String, String> SEATS = new HashMap<>();
    private static BufferedWriter frames;
    private static BufferedWriter events;

    static boolean recording() {
        return frames != null;
    }

    static void start(String label) {
        stop();
        Minecraft minecraft = Minecraft.getInstance();
        String output = System.getProperty("region02.output");
        Path directory = output != null ? Path.of(output) : minecraft.gameDirectory.toPath().resolve("region02");
        String name = "client-" + minecraft.getUser().getName() + "-" + label;
        try {
            Files.createDirectories(directory);
            frames = Files.newBufferedWriter(directory.resolve(name + ".csv"));
            events = Files.newBufferedWriter(directory.resolve(name + "-events.csv"));
            frames.write(HEADER + "\n");
            events.write("wall_us,type,details\n");
            SEATS.clear();
        } catch (IOException e) {
            fail(e);
        }
    }

    static void stop() {
        try {
            if (frames != null) {
                frames.close();
            }
            if (events != null) {
                events.close();
            }
        } catch (IOException e) {
            LOG.error("Could not close a recording", e);
        }
        frames = null;
        events = null;
    }

    static void event(String type, String details) {
        if (events == null) {
            return;
        }
        try {
            events.write(RegionLog.wallMicros() + "," + type + ",\"" + details.replace('"', '\'') + "\"\n");
            events.flush();
        } catch (IOException e) {
            fail(e);
        }
    }

    private static void fail(IOException e) {
        LOG.error("Recording failed", e);
        frames = null;
        events = null;
    }

    @SubscribeEvent
    static void frame(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (frames == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || minecraft.level == null
                || minecraft.player == null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Camera camera = event.getCamera();
        Vec3 at = camera.getPosition();
        StringBuilder row = new StringBuilder(256);
        row.append(RegionLog.wallMicros()).append(',')
                .append(CLOCK.isRunning() ? CLOCK.at(partial) : -1).append(',').append(partial).append(',')
                .append(camera.isDetached() ? 0 : 1).append(',')
                .append(at.x).append(',').append(at.y).append(',').append(at.z).append(',');
        if (minecraft.player.getVehicle() instanceof CraftEntity own && own.seatOf(minecraft.player) >= 0) {
            int seat = own.seatOf(minecraft.player);
            Vec eye = own.pose(partial).toWorld(CraftDesign.eye(seat));
            row.append(own.craftId()).append(',').append(seat).append(',')
                    .append(eye.x()).append(',').append(eye.y()).append(',').append(eye.z()).append(',');
        } else {
            row.append(",,,,,");
        }
        String separator = "";
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof CraftEntity craft) {
                CraftPose pose = craft.pose(partial);
                row.append(separator).append(craft.craftId()).append(':').append(pose.position().x()).append(':')
                        .append(pose.position().y()).append(':').append(pose.position().z());
                separator = "|";
            }
        }
        row.append(',');
        separator = "";
        for (AbstractClientPlayer player : minecraft.level.players()) {
            if (player != minecraft.player) {
                Vec3 p = player.getPosition(partial);
                row.append(separator).append(player.getScoreboardName()).append(':').append(p.x).append(':')
                        .append(p.y).append(':').append(p.z);
                separator = "|";
            }
        }
        LocalPlayer self = minecraft.player;
        row.append(',').append(self.getYRot()).append(',').append(self.yRotO).append(',').append(self.getXRot())
                .append(',').append(self.xRotO).append(',').append(camera.getYRot()).append(',')
                .append(camera.getXRot()).append(',').append(self.isPassenger() ? 1 : 0).append(',')
                .append(minecraft.isWindowActive() ? 1 : 0);
        if (self.getVehicle() instanceof CraftEntity ridden) {
            for (float fraction : new float[] {0f, 1f}) {
                spacemod.craft.math.Quat q = ridden.pose(fraction).rotation();
                row.append(',').append(q.x()).append(',').append(q.y()).append(',').append(q.z()).append(',')
                        .append(q.w());
            }
        } else {
            row.append(",,,,,,,,");
        }
        try {
            frames.append(row).append('\n');
        } catch (IOException e) {
            fail(e);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        ClockSync received = ClockSync.received();
        if (level == null || received == null) {
            CLOCK.reset();
            return;
        }
        CLOCK.tick(received.micros());
        if (frames == null) {
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            String seat = player.getVehicle() instanceof CraftEntity craft
                    ? craft.craftId() + "/" + craft.seatOf(player) : "none";
            String before = SEATS.put(player.getScoreboardName(), seat);
            if (before != null && !before.equals(seat)) {
                event("seat", "player=" + player.getScoreboardName() + ";from=" + before + ";to=" + seat);
            }
        }
    }

    private static void presence(String type, Entity entity) {
        if (!entity.level().isClientSide) {
            return;
        }
        if (entity instanceof CraftEntity craft) {
            event(type, "craft=" + craft.craftId());
        } else if (entity instanceof AbstractClientPlayer player) {
            event(type, "player=" + player.getScoreboardName());
        }
    }

    @SubscribeEvent
    static void joined(EntityJoinLevelEvent event) {
        presence("added", event.getEntity());
    }

    @SubscribeEvent
    static void left(EntityLeaveLevelEvent event) {
        presence("removed", event.getEntity());
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        event("disconnect", "");
        stop();
    }

    // For recording by hand, outside the scripted session.
    @SubscribeEvent
    static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("region02rec")
                .then(net.minecraft.commands.Commands.literal("start").then(net.minecraft.commands.Commands
                        .argument("label", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                            start(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "label"));
                            return 1;
                        })))
                .then(net.minecraft.commands.Commands.literal("stop").executes(c -> {
                    stop();
                    return 1;
                })));
    }

    private RegionRecorder() {}
}
