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
import spacemod.InstrumentConfig;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;

/** Steps the in-flight panels through their sizes, from any seat of a craft in space (UI-06 R8). */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class InstrumentSizeKey {
    private static final KeyMapping SIZE = new KeyMapping("key.spacemod.instrument_size",
            KeyConflictContext.IN_GAME, KeyModifier.NONE, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET,
            "key.categories.spacemod");

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(SIZE);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        while (SIZE.consumeClick()) {
            // Handled by the press events below; discard the vanilla queue.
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
        if (minecraft.player != null && minecraft.player.getVehicle() instanceof CraftEntity
                && minecraft.player.level().dimension() == SpaceDimension.KEY && minecraft.screen == null
                && minecraft.getOverlay() == null && SIZE.isActiveAndMatches(key)) {
            InstrumentConfig.SIZE.set(InstrumentConfig.SIZE.get().next());
            InstrumentConfig.SIZE.save();
        }
    }

    private InstrumentSizeKey() {}
}
