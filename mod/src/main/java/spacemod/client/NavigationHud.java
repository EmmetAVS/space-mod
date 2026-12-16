package spacemod.client;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.instruments.NavigationPanel;
import spacemod.space.SpaceDimension;

/** Read-only overlay for the local player's seat, using the sky's display time. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class NavigationHud {
    private static final int MARGIN = 4;
    private static final int LINE_HEIGHT = 10;

    private static CraftEntity seatedCraft;
    private static List<String> lines = List.of();

    /** Called once per client tick in space, after receiving and updating display time. */
    static void update(Entity vehicle, long displayTime) {
        if (vehicle instanceof CraftEntity craft && !craft.isRemoved()) {
            seatedCraft = craft;
            // CTRL-01 supplies the propellant reading when it adds the fuel model.
            lines = NavigationPanel.lines(craft.orbit(), craft.shortId(), displayTime, Optional.empty());
        } else {
            clear();
        }
    }

    static void clear() {
        seatedCraft = null;
        lines = List.of();
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "navigation"), NavigationHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (seatedCraft == null || seatedCraft.isRemoved() || minecraft.player == null || minecraft.level == null
                || minecraft.level.dimension() != SpaceDimension.KEY || minecraft.player.getVehicle() != seatedCraft
                || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }

        int width = 0;
        for (String line : lines) {
            width = Math.max(width, minecraft.font.width(line));
        }
        graphics.fill(MARGIN - 3, MARGIN - 3, MARGIN + width + 3,
                MARGIN + lines.size() * LINE_HEIGHT, 0x80000000);
        int y = MARGIN;
        for (String line : lines) {
            graphics.drawString(minecraft.font, line, MARGIN, y, 0xFFFFFF, true);
            y += LINE_HEIGHT;
        }
    }

    private NavigationHud() {}
}
