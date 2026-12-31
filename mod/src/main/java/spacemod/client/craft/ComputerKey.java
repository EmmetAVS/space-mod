package spacemod.client.craft;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;
import spacemod.SpaceMod;
import spacemod.client.NavigationComputerScreen;
import spacemod.craft.CraftEntity;

/** Opens the navigation computer for a pilot (UI-05 R1). The screen closes itself on the same key. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class ComputerKey {
    private static final KeyMapping COMPUTER = new KeyMapping("key.spacemod.navigation_computer",
            KeyConflictContext.IN_GAME, KeyModifier.NONE, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET,
            "key.categories.spacemod");

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(COMPUTER);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        while (COMPUTER.consumeClick()) {
            // Opened by the press events below; discard the vanilla queue.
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
        CraftEntity craft = PilotKeys.pilotedCraft(minecraft.player);
        if (craft != null && minecraft.screen == null && minecraft.getOverlay() == null
                && COMPUTER.isActiveAndMatches(key)) {
            minecraft.setScreen(new NavigationComputerScreen(COMPUTER, craft));
        }
    }

    private ComputerKey() {}
}
