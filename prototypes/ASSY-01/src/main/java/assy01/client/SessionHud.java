package assy01.client;

import assy01.Assy01;
import assy01.session.Messages;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** The session's panel, top right, and its keys, after REND-05's. Notes are typed into the chat. */
@EventBusSubscriber(modid = Assy01.MOD_ID, value = Dist.CLIENT)
public final class SessionHud {
    private static final int WIDTH = 190;
    private static final int PADDING = 5;
    private static final KeyMapping PAUSE = key("pause", GLFW.GLFW_KEY_K);
    private static final KeyMapping REPEAT = key("repeat", GLFW.GLFW_KEY_J);
    private static final KeyMapping SKIP = key("skip", GLFW.GLFW_KEY_N);
    private static final KeyMapping MARK = key("mark", GLFW.GLFW_KEY_M);

    static {
        Messages.onPanel = SessionHud::show;
    }

    private static Messages.Panel panel;
    /** What has just been pressed, shown for a couple of seconds. */
    private static String note = "";
    private static int noteTicks;
    private static int closeTicks = -1;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.assy01." + name, InputConstants.Type.KEYSYM, code, "key.categories.assy01");
    }

    private static void show(Messages.Panel message) {
        panel = message;
        if (message.finished() && closeTicks < 0) {
            closeTicks = 160;
        }
    }

    private static void note(String text) {
        note = text;
        noteTicks = 40;
    }

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        for (KeyMapping mapping : new KeyMapping[] {PAUSE, REPEAT, SKIP, MARK}) {
            event.register(mapping);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (noteTicks > 0) {
            noteTicks--;
        }
        // A finished session closes the game by itself.
        if (closeTicks > 0 && --closeTicks == 0) {
            Minecraft.getInstance().stop();
        }
        boolean active = panel != null && !panel.finished() && Minecraft.getInstance().getConnection() != null;
        press(PAUSE, active, Messages.Key.PAUSE, "");
        press(REPEAT, active, Messages.Key.REPEAT, "Again");
        press(SKIP, active, Messages.Key.SKIP, "Skipped");
        press(MARK, active, Messages.Key.MARK, "Marked");
    }

    private static void press(KeyMapping mapping, boolean active, int action, String said) {
        while (mapping.consumeClick()) {
            if (active) {
                PacketDistributor.sendToServer(new Messages.Key(action, 0));
                note(said);
            }
        }
    }

    // The number keys also pick a hotbar slot, which does no harm; they count while a step is running.
    @SubscribeEvent
    static void keyPressed(InputEvent.Key event) {
        if (panel != null && !panel.finished() && event.getAction() == GLFW.GLFW_PRESS
                && Minecraft.getInstance().screen == null && Minecraft.getInstance().getConnection() != null
                && event.getKey() >= GLFW.GLFW_KEY_1 && event.getKey() <= GLFW.GLFW_KEY_5) {
            int value = event.getKey() - GLFW.GLFW_KEY_0;
            PacketDistributor.sendToServer(new Messages.Key(Messages.Key.RATE, value));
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
        event.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Assy01.MOD_ID, "session"),
                SessionHud::render);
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
            add(font, lines, colours, (panel.paused() ? "PAUSED  " : "")
                    + (panel.left() > 0 ? panel.left() + " s left" : ""), panel.paused() ? 0xFFFF8080 : 0xFFA0C0FF);
            add(font, lines, colours, "K pause  J repeat  N skip  M noticed something  1-5 rate  T type a note",
                    0xFF909090);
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
        if (text.isEmpty()) {
            return;
        }
        for (FormattedCharSequence line : font.split(Component.literal(text), WIDTH)) {
            lines.add(line);
            colours.add(colour);
        }
    }

    private SessionHud() {}
}
