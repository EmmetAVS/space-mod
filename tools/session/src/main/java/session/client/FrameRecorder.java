package session.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import org.lwjgl.glfw.GLFW;
import session.Messages;
import session.Names;
import session.Out;
import session.Row;
import session.SessionMod;

/** Writes down every frame while a step runs, and what happens in the client. */
@EventBusSubscriber(modid = SessionMod.ID, value = Dist.CLIENT)
final class FrameRecorder {
    private record Value(String channel, int every, List<String> columns, ClientValues.FrameWriter writer) {}

    static final String PLAYER = Out.PROGRAM;
    private static final List<Value> VALUES = new ArrayList<>();
    private static final ClientAddOn ADD_ON = Names.load(System.getProperty("session.addon.client"), ClientAddOn.class,
            new ClientAddOn() {});
    private static Messages.Config config = new Messages.Config(1, 1, true, 0, 0, new String[0]);
    private static boolean on;
    private static int frame;
    private static long last;
    private static long spent;
    private static String dimension = "";
    private static final BitSet held = new BitSet();
    private static double cursorX;
    private static double cursorY;

    /** Asks the add-on and the session for their values; once, when the client is ready. */
    static void begin() {
        ClientValues values = new ClientValues();
        for (ClientSession one : new ClientSession[] {ADD_ON,
                Names.load(System.getProperty("session.client"), ClientSession.class, v -> {})}) {
            try {
                one.values(values);
            } catch (LinkageError e) {
                Out.event("missing", "text", "this product has nothing for values of " + one.getClass().getSimpleName(),
                        "why", e.toString());
            }
        }
    }

    static void add(String name, int every, List<String> columns, ClientValues.FrameWriter writer) {
        VALUES.add(new Value(PLAYER + "." + name, every, columns, writer));
    }

    static void configure(Messages.Config newConfig) {
        config = newConfig;
        Pictures.keepLast(config.before(), config.perSecond());
    }

    static void record(boolean newOn) {
        if (on && !newOn) {
            Out.flush();
        }
        on = newOn;
        last = 0;
    }

    static boolean isOn() {
        return on;
    }

    static int frame() {
        return frame;
    }

    static ClientAddOn addOn() {
        return ADD_ON;
    }

    static Entity viewpoint() {
        LocalPlayer player = Minecraft.getInstance().player;
        Entity from = ADD_ON.viewpoint(player);
        return from != null ? from : player.getVehicle() != null ? player.getVehicle() : player;
    }

    /** Where this frame draws something. */
    static Vec3 drawn(Entity entity, float partial) {
        try {
            Vec3 own = ADD_ON.drawn(entity, partial);
            if (own != null) {
                return own;
            }
        } catch (LinkageError e) {
            // This product has no such thing.
        }
        return entity.getPosition(partial);
    }

    private static Row row(String channel, List<String> columns, double t) {
        return Out.rows(channel, columns, t);
    }

    private static final List<String> FRAMES = List.of("frame", "ms ms", "game_time ticks", "x blocks", "y blocks",
            "z blocks", "yaw degrees", "pitch degrees", "used_mb MB", "riding", "dimension", "recording_us us");
    private static final List<String> DRAWN = List.of("frame", "thing", "x blocks", "y blocks", "z blocks", "from");
    private static final List<String> TIMINGS = List.of("frame", "name", "us us", "calls");
    private static final List<String> INPUT = List.of("frame", "what", "name", "value", "value2");

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void frame(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!on || minecraft.level == null || minecraft.player == null) {
            return;
        }
        long now = System.nanoTime();
        double t = Out.now();
        frame++;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Entity ridden = minecraft.player.getVehicle();
        if (config.frames() > 0 && frame % config.frames() == 0) {
            Camera camera = event.getCamera();
            Runtime runtime = Runtime.getRuntime();
            Vec3 at = camera.getPosition();
            row(PLAYER + ".frames", FRAMES, t).write(frame, last == 0 ? null : (now - last) / 1e6,
                    minecraft.level.getGameTime(), at.x, at.y, at.z, camera.getYRot(), camera.getXRot(),
                    (runtime.totalMemory() - runtime.freeMemory()) / 1_000_000,
                    ridden == null ? null : Names.of(ridden), minecraft.level.dimension().location(), spent / 1000);
        }
        last = now;
        if (config.drawn() > 0 && frame % config.drawn() == 0) {
            Entity from = viewpoint();
            Vec3 origin = drawn(from, partial);
            String name = Names.of(from);
            Row row = row(PLAYER + ".drawn", DRAWN, t);
            for (Entity entity : minecraft.level.entitiesForRendering()) {
                if (entity != from && Names.recorded(entity, config.types())) {
                    Vec3 at = drawn(entity, partial).subtract(origin);
                    row.write(frame, Names.of(entity), at.x, at.y, at.z, name);
                }
            }
        }
        for (Value value : List.copyOf(VALUES)) {
            if (value.every <= 0 || frame % value.every != 0) {
                continue;
            }
            try {
                List<String> columns = new ArrayList<>(List.of("frame"));
                columns.addAll(value.columns);
                Row row = row(value.channel, columns, t);
                value.writer.write(partial, cells -> row.write(withFrame(cells)));
            } catch (LinkageError e) {
                VALUES.remove(value);
                Out.event("missing", "text", "this product has nothing for the channel " + value.channel, "why",
                        e.toString());
            } catch (RuntimeException e) {
                VALUES.remove(value);
                broken(value.channel, e);
            }
        }
        if (!ClientValues.TIMES.isEmpty()) {
            Row row = row(PLAYER + ".timings", TIMINGS, t);
            ClientValues.TIMES.forEach((name, sum) -> row.write(frame, name, sum.nanos / 1e3, sum.calls));
            ClientValues.TIMES.clear();
        }
        Out.flushSometimes();
        spent = System.nanoTime() - now;
    }

    static Object[] withFrame(Object[] cells) {
        Object[] all = new Object[cells.length + 1];
        all[0] = frame;
        System.arraycopy(cells, 0, all, 1, cells.length);
        return all;
    }

    static void broken(String channel, RuntimeException e) {
        Out.event("error", "text", "the channel " + channel + ": " + e, "at", e.getStackTrace().length == 0 ? ""
                : e.getStackTrace()[0].getFileName() + ":" + e.getStackTrace()[0].getLineNumber());
    }

    // Keys and mouse.

    private static void input(String what, String name, Object value, Object value2) {
        if (on && config.input()) {
            row(PLAYER + ".input", INPUT, Out.now()).write(frame, what, name, value, value2);
        }
    }

    @SubscribeEvent
    static void key(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_REPEAT) {
            input("key", InputConstants.getKey(event.getKey(), event.getScanCode()).getName(), event.getAction(), null);
        }
    }

    @SubscribeEvent
    static void mouse(InputEvent.MouseButton.Post event) {
        input("mouse", InputConstants.Type.MOUSE.getOrCreate(event.getButton()).getName(), event.getAction(), null);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            String now = minecraft.level.dimension().location().toString();
            if (!now.equals(dimension) && Out.on()) {
                Out.event("dimension", "text", now);
                dimension = now;
            }
        }
        if (!on || !config.input()) {
            return;
        }
        // Which of the game's own keys are down as it sees them, which can differ from the fingers.
        KeyMapping[] all = minecraft.options.keyMappings;
        for (int i = 0; i < all.length; i++) {
            if (all[i].isDown() != held.get(i)) {
                held.flip(i);
                input("mapping", all[i].getName(), held.get(i), null);
            }
        }
        double x = minecraft.mouseHandler.xpos();
        double y = minecraft.mouseHandler.ypos();
        if (x != cursorX || y != cursorY) {
            input("cursor", "", x, y);
            cursorX = x;
            cursorY = y;
        }
    }

    // Events.

    @SubscribeEvent
    static void appears(EntityJoinLevelEvent event) {
        entity(event.getEntity(), "appears");
    }

    @SubscribeEvent
    static void goes(EntityLeaveLevelEvent event) {
        entity(event.getEntity(), "goes");
    }

    private static void entity(Entity entity, String what) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!Out.on() || !entity.level().isClientSide || minecraft.player == null || entity == minecraft.player
                || !Names.recorded(entity, config.types())) {
            return;
        }
        Out.event("entity", "thing", Names.of(entity), "text", what + " in " + PLAYER + "'s client", "away_m",
                Math.round(10 * Math.sqrt(entity.distanceToSqr(minecraft.player))) / 10.0);
    }

    @SubscribeEvent
    static void mounts(EntityMountEvent event) {
        if (Out.on() && event.getLevel().isClientSide && event.getEntityMounting() instanceof Player player) {
            Out.event("seat", "who", player.getScoreboardName(), "text", (event.isMounting() ? "sits in "
                    : "gets up from ") + Names.of(event.getEntityBeingMounted()) + " in " + PLAYER + "'s client");
        }
    }

    @SubscribeEvent
    static void opens(ScreenEvent.Opening event) {
        if (Out.on() && event.getNewScreen() != null) {
            Out.event("screen", "text", event.getNewScreen().getClass().getSimpleName());
        }
    }

    @SubscribeEvent
    static void plays(PlaySoundEvent event) {
        SoundInstance sound = event.getOriginalSound();
        if (on && sound != null) {
            Out.event("sound", "text", sound.getLocation().toString(), "source", sound.getSource().getName(), "at",
                    Map.of("x", round(sound.getX()), "y", round(sound.getY()), "z", round(sound.getZ())));
        }
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    private FrameRecorder() {}
}
