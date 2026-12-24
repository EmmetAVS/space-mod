package rend05.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import region02.net.Payloads;
import rend05.view.FramePlan;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/**
 * The session's panel (top right) and keys, after REGION-02's, and two aids for finding the craft to
 * watch: an arrow at the edge of the screen, and in steps that need it a view that follows the craft.
 * Notes are typed into the chat.
 */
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
        return new KeyMapping("key.rend05." + name, InputConstants.Type.KEYSYM, code, "key.categories.rend05");
    }

    public static void show(Payloads.Step message) {
        step = message;
        if (message.finished() && closeTicks < 0) {
            closeTicks = 200;
        }
    }

    static int stepNumber() {
        return step == null ? 0 : step.number();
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

    /** The drawing of the craft to watch in the last picture, or null. */
    private static FramePlan.Drawn watched() {
        UUID watch = ClientCraft.control().watch().orElse(null);
        ClientCraft.Picture picture = ClientCraft.picture();
        if (watch == null || picture == null) {
            return null;
        }
        return picture.drawn().stream().filter(d -> d.id().equals(watch) && !d.hidden()).findFirst().orElse(null);
    }

    private static Vec fromCamera(FramePlan.Drawn drawn) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return drawn.centre().sub(new Vec(camera.x, camera.y, camera.z));
    }

    // Before a frame is set up: turns the player's own look towards where the craft was last drawn.
    @SubscribeEvent
    static void follow(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        FramePlan.Drawn drawn = ClientCraft.control().autoLook() ? watched() : null;
        if (player == null || drawn == null || minecraft.screen != null) {
            return;
        }
        Vec look = fromCamera(drawn).scale(1 / Math.max(drawn.distance(), 1e-6));
        if (player.getVehicle() instanceof CraftEntity own) {
            // A seated player's look is relative to their craft.
            Quat q = own.pose(event.getPartialTick().getGameTimeDeltaPartialTick(true)).rotation();
            look = q.conjugate().apply(look);
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x(), look.z()));
        float pitch = (float) Math.toDegrees(-Math.asin(Math.clamp(look.y(), -1, 1)));
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath("rend05", "session"), SessionHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        FramePlan.Drawn watched = watched();
        if (watched != null && ClientCraft.control().arrow()) {
            arrow(graphics, watched);
        }
        if (step == null) {
            return;
        }
        Font font = minecraft.font;
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        add(font, lines, colours, step.number() + "/" + step.total() + "  " + step.title(), 0xFFFFE080);
        add(font, lines, colours, withKeys(minecraft, step.text()), 0xFFFFFFFF);
        if (!step.finished()) {
            add(font, lines, colours, (step.paused() ? "PAUSED  " : "") + step.secondsLeft() + " s left",
                    step.paused() ? 0xFFFF8080 : 0xFFA0C0FF);
            if (watched != null) {
                add(font, lines, colours, "The craft to watch: " + Math.round(watched.distance()) + " m", 0xFFC0C0C0);
            }
            add(font, lines, colours, "K pause  J repeat  N skip  M noticed something  T type a note",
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

    /** At the edge of the screen, towards a craft that is not in view. */
    private static void arrow(GuiGraphics graphics, FramePlan.Drawn drawn) {
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Vec to = fromCamera(drawn);
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        Vector3f ahead = camera.getLookVector();
        double x = -(to.x() * left.x + to.y() * left.y + to.z() * left.z);
        double y = to.x() * up.x + to.y() * up.y + to.z() * up.z;
        double z = to.x() * ahead.x + to.y() * ahead.y + to.z() * ahead.z;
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

    private SessionHud() {}
}
