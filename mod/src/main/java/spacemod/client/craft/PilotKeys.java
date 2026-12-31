package spacemod.client.craft;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.craft.PilotInput;
import spacemod.space.SpaceDimension;

/** Control intent only. The server decides whether the local player can fly. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class PilotKeys {
    private static final KeyMapping PITCH_UP = key("pitch_up", GLFW.GLFW_KEY_KP_8);
    private static final KeyMapping PITCH_DOWN = key("pitch_down", GLFW.GLFW_KEY_KP_2);
    private static final KeyMapping YAW_LEFT = key("yaw_left", GLFW.GLFW_KEY_KP_4);
    private static final KeyMapping YAW_RIGHT = key("yaw_right", GLFW.GLFW_KEY_KP_6);
    private static final KeyMapping ROLL_LEFT = key("roll_left", GLFW.GLFW_KEY_KP_7);
    private static final KeyMapping ROLL_RIGHT = key("roll_right", GLFW.GLFW_KEY_KP_9);
    private static final KeyMapping THROTTLE_UP = key("throttle_up", GLFW.GLFW_KEY_EQUAL);
    private static final KeyMapping THROTTLE_DOWN = key("throttle_down", GLFW.GLFW_KEY_MINUS);
    private static final KeyMapping ENGINE = key("engine", GLFW.GLFW_KEY_I);
    private static final KeyMapping[] KEYS = {
        PITCH_UP, PITCH_DOWN, YAW_LEFT, YAW_RIGHT, ROLL_LEFT, ROLL_RIGHT, THROTTLE_UP, THROTTLE_DOWN, ENGINE
    };

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        for (KeyMapping mapping : KEYS) {
            event.register(mapping);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        for (KeyMapping mapping : KEYS) {
            // Vanilla queues repeats too; discrete commands use the press events below.
            while (mapping.consumeClick()) {
                // Discard the vanilla queue.
            }
        }
        CraftEntity craft = pilotedCraft(minecraft.player);
        if (craft != null) {
            int steering = minecraft.screen == null ? steering() : 0;
            PacketDistributor.sendToServer(new PilotInput(craft.getId(), steering, 0, false));
        }
    }

    @SubscribeEvent
    static void keyPressed(InputEvent.Key event) {
        if (event.getAction() == GLFW.GLFW_PRESS) {
            press(InputConstants.getKey(event.getKey(), event.getScanCode()));
        }
    }

    @SubscribeEvent
    static void mousePressed(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == GLFW.GLFW_PRESS && Minecraft.getInstance().mouseHandler.isMouseGrabbed()) {
            press(InputConstants.Type.MOUSE.getOrCreate(event.getButton()));
        }
    }

    private static void press(InputConstants.Key key) {
        Minecraft minecraft = Minecraft.getInstance();
        CraftEntity craft = pilotedCraft(minecraft.player);
        if (craft == null || minecraft.screen != null || minecraft.getOverlay() != null) {
            return;
        }
        int up = THROTTLE_UP.isActiveAndMatches(key) ? 1 : 0;
        int down = THROTTLE_DOWN.isActiveAndMatches(key) ? 1 : 0;
        boolean toggle = ENGINE.isActiveAndMatches(key);
        if (up != down || toggle) {
            PacketDistributor.sendToServer(new PilotInput(craft.getId(), steering(), up - down, toggle));
        }
    }

    private static int steering() {
        return held(PITCH_UP, PilotInput.PITCH_UP) | held(PITCH_DOWN, PilotInput.PITCH_DOWN)
                | held(YAW_LEFT, PilotInput.YAW_LEFT) | held(YAW_RIGHT, PilotInput.YAW_RIGHT)
                | held(ROLL_LEFT, PilotInput.ROLL_LEFT) | held(ROLL_RIGHT, PilotInput.ROLL_RIGHT);
    }

    /** The orbiting craft that the player pilots, or null. */
    public static CraftEntity pilotedCraft(LocalPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()
                || player.level().dimension() != SpaceDimension.KEY) {
            return null;
        }
        return player.getVehicle() instanceof CraftEntity craft && craft.isAlive()
                && craft.seatOf(player) == 0 && craft.orbit().isPresent() ? craft : null;
    }

    private static KeyMapping key(String name, int defaultKey) {
        return new KeyMapping("key.spacemod." + name, KeyConflictContext.IN_GAME, KeyModifier.NONE,
                InputConstants.Type.KEYSYM, defaultKey, "key.categories.spacemod");
    }

    private static int held(KeyMapping mapping, int bit) {
        return mapping.isDown() ? bit : 0;
    }

    private PilotKeys() {}
}
