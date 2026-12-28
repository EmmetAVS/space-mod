package region04session.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import region04session.Messages;
import region04session.SessionMod;

/** The session's panel (top right), its keys, and joining again after the server was killed. */
@EventBusSubscriber(modid = SessionMod.ID, value = Dist.CLIENT)
public final class SessionClient {
    private static final String ADDRESS = System.getProperty("region04.join");
    private static final int WIDTH = 190;
    private static final int PADDING = 5;
    /** Longer than the server lives after sending a player away (the platform step). */
    private static final int REJOIN_TICKS = 100;
    private static final KeyMapping PAUSE = key("pause", GLFW.GLFW_KEY_K);
    private static final KeyMapping REPEAT = key("repeat", GLFW.GLFW_KEY_J);
    private static final KeyMapping SKIP = key("skip", GLFW.GLFW_KEY_N);
    private static final KeyMapping MARK = key("mark", GLFW.GLFW_KEY_M);
    private static final KeyMapping ZOOM = key("zoom", GLFW.GLFW_KEY_C);

    private static Messages.Panel panel;
    /** What this player has just pressed, shown for a couple of seconds. */
    private static String note = "";
    private static int noteTicks;
    private static int closeTicks = -1;
    private static boolean placed;
    private static boolean joined;
    private static int wait;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.region04session." + name, InputConstants.Type.KEYSYM, code,
                "key.categories.region04session");
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        Messages.onPanel = message -> {
            panel = message;
            if (message.finished() && closeTicks < 0) {
                closeTicks = 200;
            }
        };
        Messages.onRecord = message -> {
            var options = Minecraft.getInstance().options;
            options.renderDistance().set(message.renderDistance());
            options.enableVsync().set(false);
            options.framerateLimit().set(message.uncapped() ? 260 : 120); // 260 is Minecraft's "unlimited".
            if (message.label().isEmpty()) {
                FrameRecorder.stop();
            } else {
                FrameRecorder.start(message.label());
            }
        };
    }

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        for (KeyMapping mapping : new KeyMapping[] {PAUSE, REPEAT, SKIP, MARK, ZOOM}) {
            event.register(mapping);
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
        Minecraft minecraft = Minecraft.getInstance();
        if (ADDRESS != null && !placed) {
            placed = true;
            sideBySide(minecraft);
        }
        rejoin(minecraft);
        if (noteTicks > 0) {
            noteTicks--;
        }
        if (closeTicks > 0 && --closeTicks == 0) {
            FrameRecorder.stop();
            minecraft.stop();
        }
        boolean active = panel != null && !panel.finished() && minecraft.getConnection() != null;
        press(PAUSE, Messages.Key.PAUSE, active);
        press(REPEAT, Messages.Key.REPEAT, active);
        press(SKIP, Messages.Key.SKIP, active);
        if (press(MARK, Messages.Key.MARK, active)) {
            FrameRecorder.event("mark", "");
            note("Marked");
        }
    }

    /** The game's thread is the one that owns its window. */
    private static void sideBySide(Minecraft minecraft) {
        long window = minecraft.getWindow().getWindow();
        int[] x = new int[1];
        int[] y = new int[1];
        int[] width = new int[1];
        int[] height = new int[1];
        GLFW.glfwGetMonitorWorkarea(GLFW.glfwGetPrimaryMonitor(), x, y, width, height);
        if (width[0] < 600 || minecraft.getWindow().isFullscreen()) {
            return;
        }
        int half = width[0] / 2;
        int title = 30;
        GLFW.glfwSetWindowSize(window, half, Math.min(height[0] - title, half * 3 / 4));
        GLFW.glfwSetWindowPos(window, x[0] + (minecraft.getUser().getName().equals("PlayerB") ? half : 0),
                y[0] + title);
    }

    private static void rejoin(Minecraft minecraft) {
        if (ADDRESS == null) {
            return;
        }
        if (minecraft.level != null) {
            joined = true;
            wait = 0;
        } else if (joined && closeTicks < 0 && (minecraft.screen instanceof DisconnectedScreen
                || minecraft.screen instanceof TitleScreen) && ++wait >= REJOIN_TICKS) {
            wait = 0;
            ConnectScreen.startConnecting(new TitleScreen(), minecraft, ServerAddress.parseString(ADDRESS),
                    new ServerData("REGION-04 session", ADDRESS, ServerData.Type.OTHER), false, null);
        }
    }

    private static boolean press(KeyMapping mapping, int action, boolean active) {
        boolean pressed = false;
        while (mapping.consumeClick()) {
            if (active) {
                send(action, 0);
                pressed = true;
            }
        }
        return pressed;
    }

    private static void send(int action, int value) {
        PacketDistributor.sendToServer(new Messages.Key(action, value));
    }

    private static void note(String text) {
        note = text;
        noteTicks = 40;
    }

    // The number keys also pick a hotbar slot, which does no harm; they count only while asked for.
    @SubscribeEvent
    static void keyPressed(InputEvent.Key event) {
        if (panel != null && panel.rating() && event.getAction() == GLFW.GLFW_PRESS
                && Minecraft.getInstance().screen == null && event.getKey() >= GLFW.GLFW_KEY_1
                && event.getKey() <= GLFW.GLFW_KEY_5) {
            int value = event.getKey() - GLFW.GLFW_KEY_0;
            send(Messages.Key.RATE, value);
            note("You rated " + value);
        }
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (panel != null && !panel.finished()) {
            panel = null;
        }
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(SessionMod.ID, "panel"), SessionClient::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (panel == null || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        Font font = minecraft.font;
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        add(font, lines, colours, panel.number() + "/" + panel.total() + "  " + panel.title(), 0xFFFFE080);
        add(font, lines, colours, panel.text(), 0xFFFFFFFF);
        if (!panel.finished()) {
            add(font, lines, colours, (panel.paused() ? "PAUSED  " : "") + panel.secondsLeft() + " s left   you are "
                    + minecraft.getUser().getName() + "   " + minecraft.getFps() + " fps",
                    panel.paused() ? 0xFFFF8080 : 0xFFA0C0FF);
            add(font, lines, colours, "K pause  J repeat  N skip  M noticed something  C zoom  T note", 0xFF909090);
        }
        if (noteTicks > 0) {
            add(font, lines, colours, note, 0xFF80FF80);
        }
        int left = graphics.guiWidth() - WIDTH - PADDING;
        graphics.fill(left - PADDING, 0, graphics.guiWidth(), 2 * PADDING + 10 * lines.size(), 0xA0000000);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(font, lines.get(i), left, PADDING + 10 * i, colours.get(i), false);
        }
    }

    private static void add(Font font, List<FormattedCharSequence> lines, List<Integer> colours, String text,
            int colour) {
        for (FormattedCharSequence line : font.split(Component.literal(text), WIDTH)) {
            lines.add(line);
            colours.add(colour);
        }
    }

    private SessionClient() {}
}
