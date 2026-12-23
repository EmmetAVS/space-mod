package region02.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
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
import region02.net.Payloads;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;

/** The session's panel (top right) and keys. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SessionHud {
    private static final int WIDTH = 190;
    private static final int PADDING = 5;
    private static final KeyMapping PAUSE = key("pause", GLFW.GLFW_KEY_K);
    private static final KeyMapping REPEAT = key("repeat", GLFW.GLFW_KEY_J);
    private static final KeyMapping SKIP = key("skip", GLFW.GLFW_KEY_N);
    private static final KeyMapping MARK = key("mark", GLFW.GLFW_KEY_M);

    private static Payloads.Step step;
    /** What this player has just pressed, shown for a couple of seconds. */
    private static String note = "";
    private static int noteTicks;
    private static int closeTicks = -1;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.region02." + name, InputConstants.Type.KEYSYM, code, "key.categories.region02");
    }

    static void show(Payloads.Step message) {
        step = message;
        if (message.finished() && closeTicks < 0) {
            closeTicks = 200;
        }
    }

    private static void send(int action, int value) {
        PacketDistributor.sendToServer(new Payloads.Key(action, value));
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
            RegionRecorder.stop();
            Minecraft.getInstance().stop();
        }
        boolean active = step != null && !step.finished() && Minecraft.getInstance().getConnection() != null;
        while (PAUSE.consumeClick()) {
            if (active) {
                send(Payloads.Key.PAUSE, 0);
            }
        }
        while (REPEAT.consumeClick()) {
            if (active) {
                send(Payloads.Key.REPEAT, 0);
            }
        }
        while (SKIP.consumeClick()) {
            if (active) {
                send(Payloads.Key.SKIP, 0);
            }
        }
        while (MARK.consumeClick()) {
            if (active) {
                RegionRecorder.event("mark", "step=" + step.number());
                send(Payloads.Key.MARK, 0);
                note("Marked");
            }
        }
    }

    // The number keys also pick a hotbar slot, which does no harm; they count only while asked for.
    @SubscribeEvent
    static void keyPressed(InputEvent.Key event) {
        if (step != null && step.rating() && event.getAction() == GLFW.GLFW_PRESS
                && Minecraft.getInstance().screen == null && event.getKey() >= GLFW.GLFW_KEY_1
                && event.getKey() <= GLFW.GLFW_KEY_5) {
            int value = event.getKey() - GLFW.GLFW_KEY_0;
            send(Payloads.Key.RATE, value);
            note("You rated " + value);
        }
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (step != null && !step.finished()) {
            step = null;
        }
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath("region02", "session"), SessionHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (step == null || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        Font font = minecraft.font;
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        add(font, lines, colours, step.number() + "/" + step.total() + "  " + step.title(), 0xFFFFE080);
        add(font, lines, colours, withKeys(minecraft, step.text()), 0xFFFFFFFF);
        if (!step.finished()) {
            add(font, lines, colours, (step.paused() ? "PAUSED  " : "") + step.secondsLeft() + " s left"
                    + (RegionRecorder.recording() ? "  ● recording" : ""),
                    step.paused() ? 0xFFFF8080 : 0xFFA0C0FF);
            add(font, lines, colours, others(minecraft.player), 0xFFC0C0C0);
            add(font, lines, colours, "K pause  J repeat  N skip  M noticed something", 0xFF909090);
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

    /** Replaces each {@code {name}} by the key bound to the product's {@code key.spacemod.name}. */
    private static String withKeys(Minecraft minecraft, String text) {
        if (text.indexOf('{') < 0) {
            return text;
        }
        for (KeyMapping mapping : minecraft.options.keyMappings) {
            if (mapping.getName().startsWith("key.spacemod.")) {
                text = text.replace("{" + mapping.getName().substring("key.spacemod.".length()) + "}",
                        mapping.getTranslatedKeyMessage().getString());
            }
        }
        return text;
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

    /** How far each other craft is from the viewer's, so that the eye has something to check. */
    private static String others(LocalPlayer player) {
        Entity from = player.getVehicle() instanceof CraftEntity own ? own : player;
        StringBuilder out = new StringBuilder();
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (entity instanceof CraftEntity && entity != from) {
                out.append(out.isEmpty() ? "Craft at " : ", ")
                        .append(Math.round(entity.position().distanceTo(from.position()))).append(" m");
            }
        }
        return out.isEmpty() ? "No other craft in view" : out.toString();
    }

    private SessionHud() {}
}
