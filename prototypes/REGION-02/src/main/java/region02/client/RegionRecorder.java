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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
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
            + "rot0_x,rot0_y,rot0_z,rot0_w,rot1_x,rot1_y,rot1_z,rot1_w,"
            // What the camera-angle event of this frame was given and what it left: yaw and pitch in and out,
            // whether the camera's entity is the local player, and the rotation the craft code was given.
            + "ev_in_yaw,ev_in_pitch,ev_out_yaw,ev_out_pitch,ev_is_player,ev_craft_is_ridden,"
            + "ev_rot_x,ev_rot_y,ev_rot_z,ev_rot_w,ev_calls,"
            // The player's head yaw and its previous tick's: what the game's camera takes for a rider.
            + "p_head,p_head_old,"
            // The game ticks the local player, and so sends its look to the server, only while the chunk
            // it stands in is loaded here: its tick count and whether that chunk is.
            + "p_tick,p_chunk,"
            // Whether the craft the player rides is being ticked here: its tick count, whether the level's
            // list of ticking entities holds it (-1: not readable), whether the level runs normally, and
            // how many passengers the craft has here.
            + "craft_tick,craft_in_list,level_normal,craft_passengers,"
            // Whether the level counts the craft's chunk as one it ticks entities in, and the status of the
            // craft's section of entities.
            + "craft_chunk_ticking,craft_section";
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

    // What the camera-angle event sees, before and after the product's handler (this only observes).
    private static float inYaw;
    private static float inPitch;
    private static float outYaw;
    private static float outPitch;
    private static int isPlayer = -1;
    private static int ridden = -1;
    private static String usedRotation = ",,,";
    private static int calls;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void anglesIn(ViewportEvent.ComputeCameraAngles event) {
        Minecraft minecraft = Minecraft.getInstance();
        Entity viewer = event.getCamera().getEntity();
        inYaw = event.getYaw();
        inPitch = event.getPitch();
        isPlayer = viewer == minecraft.player ? 1 : 0;
        calls++;
        if (viewer != null && viewer.getVehicle() instanceof CraftEntity craft) {
            ridden = minecraft.player != null && craft == minecraft.player.getVehicle() ? 1 : 0;
            spacemod.craft.math.Quat q = craft.pose((float) event.getPartialTick()).rotation();
            usedRotation = q.x() + "," + q.y() + "," + q.z() + "," + q.w();
        } else {
            ridden = -1;
            usedRotation = ",,,";
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void anglesOut(ViewportEvent.ComputeCameraAngles event) {
        outYaw = event.getYaw();
        outPitch = event.getPitch();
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
        row.append(',').append(inYaw).append(',').append(inPitch).append(',').append(outYaw).append(',')
                .append(outPitch).append(',').append(isPlayer).append(',').append(ridden).append(',')
                .append(usedRotation).append(',').append(calls).append(',').append(self.yHeadRot).append(',')
                .append(self.yHeadRotO).append(',').append(self.tickCount).append(',')
                .append(minecraft.level.hasChunkAt(self.getBlockX(), self.getBlockZ()) ? 1 : 0);
        if (self.getVehicle() instanceof CraftEntity vehicle) {
            row.append(',').append(vehicle.tickCount).append(',').append(inTickList(minecraft.level, vehicle))
                    .append(',').append(minecraft.level.tickRateManager().runsNormally() ? 1 : 0).append(',')
                    .append(vehicle.getPassengers().size()).append(',').append(chunkTicking(minecraft.level, vehicle));
        } else {
            row.append(",,,,,,");
        }
        calls = 0;
        try {
            frames.append(row).append('\n');
        } catch (IOException e) {
            fail(e);
        }
    }

    /** "ticking-chunk,section-status", or "-1,-1" when the level's entity storage cannot be read. */
    private static String chunkTicking(ClientLevel level, Entity entity) {
        try {
            java.lang.reflect.Field storageField = ClientLevel.class.getDeclaredField("entityStorage");
            storageField.setAccessible(true);
            Object storage = storageField.get(level);
            java.lang.reflect.Field chunks = storage.getClass().getDeclaredField("tickingChunks");
            chunks.setAccessible(true);
            long chunk = entity.chunkPosition().toLong();
            boolean ticking = (Boolean) chunks.getType().getMethod("contains", long.class)
                    .invoke(chunks.get(storage), chunk);
            java.lang.reflect.Field sections = storage.getClass().getDeclaredField("sectionStorage");
            sections.setAccessible(true);
            Object section = sections.get(storage).getClass().getMethod("getSection", long.class).invoke(
                    sections.get(storage), net.minecraft.core.SectionPos.asLong(entity.blockPosition()));
            String status = section == null ? "none" : String.valueOf(section.getClass().getMethod("getStatus")
                    .invoke(section));
            return (ticking ? 1 : 0) + "," + status;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "-1,-1";
        }
    }

    private static java.lang.reflect.Field tickingEntities;
    private static boolean tickingEntitiesTried;

    /** 1 or 0 whether the level's list of entities it ticks holds {@code entity}; -1 if it cannot be read. */
    private static int inTickList(ClientLevel level, Entity entity) {
        try {
            if (!tickingEntitiesTried) {
                tickingEntitiesTried = true;
                tickingEntities = ClientLevel.class.getDeclaredField("tickingEntities");
                tickingEntities.setAccessible(true);
            }
            if (tickingEntities == null) {
                return -1;
            }
            Object list = tickingEntities.get(level);
            return (Boolean) list.getClass().getMethod("contains", Entity.class).invoke(list, entity) ? 1 : 0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            tickingEntities = null;
            return -1;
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
        // Where it was and, for a removal, why: the game's own reason tells a removal the server sent
        // (DISCARDED) from a chunk that went (UNLOADED_TO_CHUNK) or the player's own leaving.
        String where = String.format(java.util.Locale.ROOT, ";at=%.1f %.1f %.1f;chunk_loaded=%s;reason=%s",
                entity.getX(), entity.getY(), entity.getZ(), entity.level().hasChunkAt(entity.blockPosition()),
                entity.getRemovalReason());
        if (entity instanceof CraftEntity craft) {
            event(type, "craft=" + craft.craftId() + where);
        } else if (entity instanceof AbstractClientPlayer player) {
            event(type, "player=" + player.getScoreboardName() + where);
        }
    }

    // The client's chunks coming and going, in its log: the timeline to set beside a sitting.
    @SubscribeEvent
    static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide()) {
            LOG.info("REGION-02 chunk load {} {}", event.getChunk().getPos().x, event.getChunk().getPos().z);
        }
    }

    @SubscribeEvent
    static void chunkUnloaded(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            LOG.info("REGION-02 chunk unload {} {}", event.getChunk().getPos().x, event.getChunk().getPos().z);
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
