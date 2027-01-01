package session.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3f;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import session.Messages;
import session.Out;
import session.SessionMod;

/** A client's part: its window's place, the panel, the keys, pointing at things, and joining again. */
@EventBusSubscriber(modid = SessionMod.ID, value = Dist.CLIENT)
public final class SessionClient {
    private static final String ADDRESS = System.getProperty("session.join");
    private static final boolean UNATTENDED = Boolean.getBoolean("session.unattended");
    /** For a mod whose own displays are at the top right. */
    private static final boolean PANEL_AT_BOTTOM = "bottom-right".equals(System.getProperty("session.panelCorner"));
    private static final int WIDTH = 200;
    private static final int PADDING = 5;
    private static final int REJOIN_TICKS = 100;
    private static final KeyMapping PAUSE = key("pause", GLFW.GLFW_KEY_K);
    private static final KeyMapping REPEAT = key("repeat", GLFW.GLFW_KEY_J);
    private static final KeyMapping SKIP = key("skip", GLFW.GLFW_KEY_N);
    private static final KeyMapping MARK = key("mark", GLFW.GLFW_KEY_M);
    private static final KeyMapping ZOOM = key("zoom", GLFW.GLFW_KEY_C);
    private static final Pattern NAMED = Pattern.compile("\\{([\\w.]+)}");

    private static Messages.Panel panel;
    private static Messages.Aim aim = new Messages.Aim(-1, null, false, false);
    /** What this player has just pressed, shown for a couple of seconds. */
    private static String note = "";
    private static int noteTicks;
    private static int closeTicks = -1;
    private static boolean placed;
    private static boolean begun;
    private static boolean greet;
    private static int wait;
    private static int waitFor = REJOIN_TICKS;
    private static double chatOpened = -1;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.session." + name, InputConstants.Type.KEYSYM, code, "key.categories.session");
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        if (Out.on()) {
            Messages.onClient = SessionClient::hear;
        }
    }

    private static void hear(String kind, String json) {
        switch (kind) {
            case "panel" -> {
                panel = Messages.GSON.fromJson(json, Messages.Panel.class);
                if (panel.finished() && closeTicks < 0) {
                    closeTicks = UNATTENDED ? 40 : 200;
                    FrameRecorder.record(false);
                }
            }
            case "record" -> {
                Messages.Record record = Messages.GSON.fromJson(json, Messages.Record.class);
                Out.label(record.step(), record.attempt());
                var options = Minecraft.getInstance().options;
                options.renderDistance().set(record.renderDistance());
                options.enableVsync().set(false);
                options.framerateLimit().set(record.uncapped() ? 260 : 120); // 260 is Minecraft's "unlimited".
                FrameRecorder.record(record.on());
                if (!record.on()) {
                    Doer.clear();
                }
            }
            case "config" -> FrameRecorder.configure(Messages.GSON.fromJson(json, Messages.Config.class));
            case "aim" -> aim = Messages.GSON.fromJson(json, Messages.Aim.class);
            case "do" -> Doer.add(Messages.GSON.fromJson(json, Messages.Do.class));
            case "mark" -> Pictures.mark();
            case "pictures" -> {
                Messages.Shots shots = Messages.GSON.fromJson(json, Messages.Shots.class);
                if (shots.views().length == 0) {
                    Pictures.take(shots.label());
                } else {
                    Pictures.round(shots);
                }
            }
            case "rejoin" -> {
                JsonObject asked = Messages.parse(json);
                waitFor = Math.max(20, asked.get("ticks").getAsInt());
            }
            default -> { }
        }
    }

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        for (KeyMapping mapping : new KeyMapping[] {PAUSE, REPEAT, SKIP, MARK, ZOOM}) {
            event.register(mapping);
        }
    }

    /** "Chat messages can't be verified", at every joining of a server without accounts, would cover the panel. */
    @SubscribeEvent
    static void toast(ToastAddEvent event) {
        if (Out.on() && event.getToast().getToken() == SystemToast.SystemToastId.UNSECURE_SERVER_WARNING) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void fov(ViewportEvent.ComputeFov event) {
        if (ZOOM.isDown()) {
            event.setFOV(event.getFOV() / 4);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!Out.on()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!placed) {
            placed = true;
            place(minecraft);
        }
        if (!begun) {
            begun = true;
            FrameRecorder.begin();
        }
        if (greet && minecraft.player != null && minecraft.getConnection() != null) {
            greet = false;
            Messages.toServer("hello", new JsonObject());
        }
        rejoin(minecraft);
        Doer.tick(minecraft);
        Out.flushSometimes();
        if (noteTicks > 0) {
            noteTicks--;
        }
        if (closeTicks > 0 && --closeTicks == 0) {
            Out.flush();
            minecraft.stop();
        }
        boolean active = panel != null && !panel.finished() && minecraft.getConnection() != null;
        press(PAUSE, "pause", active);
        press(REPEAT, "repeat", active);
        press(SKIP, "skip", active);
        if (press(MARK, "mark", active)) {
            note("Marked");
        }
    }

    /** Once, so that a window that the requester moves stays where they put it. */
    private static void place(Minecraft minecraft) {
        String[] which = System.getProperty("session.window", "").split("/");
        if (which.length != 2 || minecraft.getWindow().isFullscreen()) {
            return;
        }
        long window = minecraft.getWindow().getWindow();
        int[] area = usable(window);
        if (area[2] < 200 || area[3] < 150) {
            return;
        }
        int[][] frame = new int[4][1];
        GLFW.glfwGetWindowFrameSize(window, frame[0], frame[1], frame[2], frame[3]);
        Windows.Place place = Windows.place(Integer.parseInt(which[1]), Integer.parseInt(which[0]) - 1, area,
                new int[] {frame[0][0], frame[1][0], frame[2][0], frame[3][0]});
        GLFW.glfwSetWindowSize(window, place.width(), place.height());
        GLFW.glfwSetWindowPos(window, place.x(), place.y());
        Out.event("window", "text", String.format(Locale.ROOT, "%d x %d at %d %d, on a display with %d x %d at %d %d",
                place.width(), place.height(), place.x(), place.y(), area[2], area[3], area[0], area[1]));
    }

    /** The usable area of the display that the middle of the window is on. */
    private static int[] usable(long window) {
        int[] x = new int[1];
        int[] y = new int[1];
        int[] width = new int[1];
        int[] height = new int[1];
        GLFW.glfwGetWindowPos(window, x, y);
        GLFW.glfwGetWindowSize(window, width, height);
        int middleX = x[0] + width[0] / 2;
        int middleY = y[0] + height[0] / 2;
        long monitor = GLFW.glfwGetPrimaryMonitor();
        PointerBuffer all = GLFW.glfwGetMonitors();
        for (int i = 0; all != null && i < all.limit(); i++) {
            var mode = GLFW.glfwGetVideoMode(all.get(i));
            GLFW.glfwGetMonitorPos(all.get(i), x, y);
            if (mode != null && middleX >= x[0] && middleX < x[0] + mode.width() && middleY >= y[0]
                    && middleY < y[0] + mode.height()) {
                monitor = all.get(i);
            }
        }
        GLFW.glfwGetMonitorWorkarea(monitor, x, y, width, height);
        return new int[] {x[0], y[0], width[0], height[0]};
    }

    /** After a restart, a kill or being sent away; also when the first attempts fail. */
    private static void rejoin(Minecraft minecraft) {
        if (ADDRESS == null || closeTicks >= 0) {
            return;
        }
        if (minecraft.level != null) {
            wait = 0;
        } else if ((minecraft.screen instanceof DisconnectedScreen || minecraft.screen instanceof TitleScreen
                || minecraft.screen instanceof JoinMultiplayerScreen) && ++wait >= waitFor) {
            wait = 0;
            waitFor = REJOIN_TICKS;
            ConnectScreen.startConnecting(new TitleScreen(), minecraft, ServerAddress.parseString(ADDRESS),
                    new ServerData("Test session", ADDRESS, ServerData.Type.OTHER), false, null);
        }
    }

    private static boolean press(KeyMapping mapping, String action, boolean active) {
        boolean pressed = false;
        while (mapping.consumeClick()) {
            if (active) {
                send(action, 0);
                pressed = true;
            }
        }
        return pressed;
    }

    private static void send(String action, int value) {
        Messages.toServer("key", new Messages.Key(action, value, Out.now()));
    }

    private static void note(String text) {
        note = text;
        noteTicks = 40;
    }

    // The number keys also pick a hotbar slot, which does no harm; they count only while asked for.
    @SubscribeEvent
    static void keyPressed(InputEvent.Key event) {
        if (panel != null && !panel.rating().isEmpty() && event.getAction() == GLFW.GLFW_PRESS
                && Minecraft.getInstance().screen == null && event.getKey() >= GLFW.GLFW_KEY_1
                && event.getKey() <= GLFW.GLFW_KEY_5) {
            int value = event.getKey() - GLFW.GLFW_KEY_0;
            send("rate", value);
            note("You rated " + value);
        }
    }

    @SubscribeEvent
    static void opening(ScreenEvent.Opening event) {
        if (Out.on() && event.getNewScreen() instanceof ChatScreen) {
            chatOpened = Out.now();
        }
    }

    /** Goes to the server just before the text does. */
    @SubscribeEvent
    static void chat(ClientChatEvent event) {
        if (Out.on() && panel != null) {
            double now = Out.now();
            Messages.toServer("typed", new Messages.Typed(chatOpened < 0 ? now : chatOpened, now));
        }
    }

    @SubscribeEvent
    static void loggedIn(ClientPlayerNetworkEvent.LoggingIn event) {
        greet = true;
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (!Out.on() || event.getPlayer() == null) {
            return;
        }
        Out.event("disconnect", "text", "this client left the server");
        FrameRecorder.record(false);
        Doer.clear();
        aim = new Messages.Aim(-1, null, false, false);
        if (panel != null && !panel.finished()) {
            panel = null;
        }
    }

    // Pointing at things.

    private static Vec3 watched(float partial) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !aim.arrow() && !aim.follow()) {
            return null;
        }
        if (aim.place() != null) {
            return new Vec3(aim.place()[0], aim.place()[1], aim.place()[2]);
        }
        Entity entity = minecraft.level.getEntity(aim.entity());
        return entity == null ? null
                : FrameRecorder.drawn(entity, partial).add(0, entity.getBbHeight() / 2, 0);
    }

    // Before a frame is set up, so that it is drawn with the new look.
    @SubscribeEvent
    static void follow(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !aim.follow() || minecraft.screen != null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 at = watched(partial);
        if (at == null) {
            return;
        }
        Vec3 way = at.subtract(minecraft.gameRenderer.getMainCamera().getPosition());
        if (way.lengthSqr() < 1e-9) {
            return;
        }
        Vec3 look = FrameRecorder.addOn().look(player, way.normalize(), partial);
        Doer.turn(player, (float) Math.toDegrees(Math.atan2(-look.x, look.z)),
                (float) Math.toDegrees(-Math.asin(Math.clamp(look.y, -1, 1))));
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        // Above what the mod under test draws, too.
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(SessionMod.ID, "panel"), SessionClient::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (panel == null || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        Vec3 watched = watched(delta.getGameTimeDeltaPartialTick(true));
        if (watched != null && aim.arrow()) {
            arrow(graphics, minecraft, watched);
        }
        Font font = minecraft.font;
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        add(font, lines, colours, panel.number() + "/" + panel.total() + "  " + panel.title(), 0xFFFFE080);
        add(font, lines, colours, withKeys(minecraft, panel.watch()), 0xFFFFFFFF);
        add(font, lines, colours, withKeys(minecraft, panel.text()), 0xFFB0FFB0);
        add(font, lines, colours, panel.rating(), 0xFFFFC060);
        if (!panel.finished()) {
            if (watched != null) {
                double away = watched.distanceTo(minecraft.gameRenderer.getMainCamera().getPosition());
                add(font, lines, colours, "What to watch is " + Math.round(away) + " m away", 0xFFC0C0C0);
            }
            add(font, lines, colours, (panel.paused() ? "PAUSED  " : "") + panel.secondsLeft() + " s left   t "
                    + String.format(Locale.ROOT, "%.1f", Out.now()) + "   you are " + minecraft.getUser().getName(),
                    panel.paused() ? 0xFFFF8080 : 0xFFA0C0FF);
            add(font, lines, colours, name(PAUSE) + " pause  " + name(REPEAT) + " repeat  " + name(SKIP) + " skip  "
                    + name(MARK) + " noticed something  " + name(ZOOM) + " zoom  "
                    + name(minecraft.options.keyChat) + " type a note", 0xFF909090);
        }
        if (noteTicks > 0) {
            add(font, lines, colours, note, 0xFF80FF80);
        }
        float scale = scale(minecraft.getWindow().getWidth(), minecraft.getWindow().getGuiScale());
        graphics.pose().pushPose();
        int height = 2 * PADDING + 10 * lines.size();
        graphics.pose().translate(graphics.guiWidth(), PANEL_AT_BOTTOM ? graphics.guiHeight() - height * scale : 0, 0);
        graphics.pose().scale(scale, scale, 1);
        int left = -WIDTH - PADDING;
        graphics.fill(left - PADDING, 0, 0, height, 0xA0000000);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(font, lines.get(i), left, PADDING + 10 * i, colours.get(i), false);
        }
        graphics.pose().popPose();
    }

    /**
     * Of the panel, as a part of the game's own scale. It leaves the left of a narrow window to the mod's displays:
     * at most 0.42 of the width, but no letter is smaller than two pixels a dot. In whole pixels, so that it is sharp.
     */
    private static float scale(int width, double guiScale) {
        int dots = Math.max(2, (int) (0.42 * width / (WIDTH + 2 * PADDING)));
        return (float) (Math.min(dots, guiScale) / guiScale);
    }

    private static String name(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().getString();
    }

    /** Replaces {@code {sneak}} or {@code {session.mark}} by the key that is bound to it. */
    private static String withKeys(Minecraft minecraft, String text) {
        if (text.indexOf('{') < 0) {
            return text;
        }
        return NAMED.matcher(text).replaceAll(found -> {
            for (KeyMapping mapping : minecraft.options.keyMappings) {
                if (mapping.getName().equals("key." + found.group(1))
                        || mapping.getName().endsWith("." + found.group(1))) {
                    return Matcher.quoteReplacement(name(mapping));
                }
            }
            return Matcher.quoteReplacement(found.group());
        });
    }

    /** At the edge of the screen, towards something that is not in view. */
    private static void arrow(GuiGraphics graphics, Minecraft minecraft, Vec3 at) {
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Vec3 to = at.subtract(camera.getPosition());
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        Vector3f ahead = camera.getLookVector();
        double x = -(to.x * left.x + to.y * left.y + to.z * left.z);
        double y = to.x * up.x + to.y * up.y + to.z * up.z;
        double z = to.x * ahead.x + to.y * ahead.y + to.z * ahead.z;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        double tanHalf = Math.tan(Math.toRadians(minecraft.options.fov().get() / 2.0));
        if (z > 0 && Math.abs(y / z) < tanHalf && Math.abs(x / z) < tanHalf * w / h) {
            return;
        }
        double angle = Math.atan2(y, x);
        double reach = 0.4 * Math.min(w, h);
        graphics.pose().pushPose();
        graphics.pose().translate(w / 2.0 + reach * Math.cos(angle), h / 2.0 - reach * Math.sin(angle), 0);
        graphics.pose().mulPose(Axis.ZP.rotation((float) -angle));
        graphics.pose().scale(2, 2, 1);
        graphics.drawString(minecraft.font, "▶", -3, -4, 0xFFFFE080, false);
        graphics.pose().popPose();
    }

    private static void add(Font font, List<FormattedCharSequence> lines, List<Integer> colours, String text,
            int colour) {
        if (text == null || text.isEmpty()) {
            return;
        }
        for (FormattedCharSequence line : font.split(Component.literal(text), WIDTH)) {
            lines.add(line);
            colours.add(colour);
        }
    }

    private SessionClient() {}
}
