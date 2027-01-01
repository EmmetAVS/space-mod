package spacemod.client;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import spacemod.InstrumentConfig;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.craft.FlightTelemetry;
import spacemod.instruments.Fuel;
import spacemod.instruments.MarkerLayout;
import spacemod.instruments.OrbitPanelText;
import spacemod.instruments.NavigationPanel;
import spacemod.instruments.NavigationText;
import spacemod.instruments.Theme.Colour;
import spacemod.space.SpaceDimension;

/** Read-only overlay for the local player's seat, using the sky's display time. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class NavigationHud {
    private static final int MARGIN = 8;
    private static final int PADDING = 8;
    private static final int ROW_HEIGHT = 11;

    /** Where this frame's panel is, or null if none was drawn. */
    private static MarkerLayout.Rect bounds;

    private static CraftEntity seatedCraft;
    private static NavigationPanel panel;
    private static Optional<FlightTelemetry> flight = Optional.empty();

    /** Called once per client tick in space, after receiving and updating display time. */
    static void update(Entity vehicle, long displayTime) {
        if (vehicle instanceof CraftEntity craft && !craft.isRemoved()) {
            seatedCraft = craft;
            flight = craft.flightTelemetry();
            Optional<Fuel> fuel = flight.map(reading -> new Fuel(
                    reading.fuelKg(), FlightTelemetry.CAPACITY_KG, reading.infiniteFuel()));
            panel = NavigationPanel.at(craft.orbit(), craft.shortId(), displayTime, fuel);
        } else {
            clear();
        }
    }

    static void clear() {
        seatedCraft = null;
        panel = null;
        flight = Optional.empty();
    }

    static MarkerLayout.Rect panel() {
        return bounds;
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "navigation"), NavigationHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        bounds = null;
        if (seatedCraft == null || seatedCraft.isRemoved() || minecraft.player == null || minecraft.level == null
                || minecraft.level.dimension() != SpaceDimension.KEY || minecraft.player.getVehicle() != seatedCraft
                || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }

        Pixels pixels = new Pixels(graphics, minecraft.font, Themes.current());
        Optional<OrbitPanelText.Engine> pilot = seatedCraft.seatOf(minecraft.player) == 0
                ? flight.map(reading -> new OrbitPanelText.Engine(reading.throttle(), reading.engineEnabled(),
                        reading.thrusting(), reading.fuelKg())) : Optional.empty();
        graphics.drawManaged(() -> {
            switch (InstrumentConfig.SIZE.get()) {
                case COMPACT -> drawCompact(pixels, pilot);
                case MINIMISED -> drawMinimised(pixels, pilot);
                case FULL -> drawFull(pixels, pilot.map(OrbitPanelText.Engine::line).orElse(""));
            }
        });
    }

    private static void drawCompact(Pixels pixels, Optional<OrbitPanelText.Engine> pilot) {
        Font font = pixels.font();
        Optional<Fuel> fuel = flight.map(reading -> new Fuel(
                reading.fuelKg(), FlightTelemetry.CAPACITY_KG, reading.infiniteFuel()));
        List<OrbitPanelText.Row> rows = OrbitPanelText.compact(panel, fuel, pilot);
        String title = panel.title().toUpperCase(Locale.ROOT);
        int width = Math.max(118, font.width(title) + 12);
        for (OrbitPanelText.Row row : rows) {
            width = Math.max(width, font.width(row.label()) + font.width(row.value()) + 18);
        }
        int height = 19 + rows.size() * 10;
        beginCard(pixels, width, height);
        pixels.text(title, 6, 5, pixels.argb(Colour.ACCENT));
        for (int i = 0; i < rows.size(); i++) {
            pixels.text(rows.get(i).label(), 6, 17 + i * 10, pixels.argb(Colour.SECONDARY));
            pixels.right(rows.get(i).value(), width - 6, 17 + i * 10, pixels.argb(Colour.TEXT));
        }
        pixels.graphics().pose().popPose();
    }

    private static void drawMinimised(Pixels pixels, Optional<OrbitPanelText.Engine> pilot) {
        List<String> lines = OrbitPanelText.minimised(panel, pilot);
        int width = 0;
        for (String line : lines) {
            width = Math.max(width, pixels.font().width(line) + 8);
        }
        beginCard(pixels, width, 4 + lines.size() * 10);
        for (int i = 0; i < lines.size(); i++) {
            pixels.text(lines.get(i), 4, 2 + i * 10, pixels.argb(Colour.TEXT));
        }
        pixels.graphics().pose().popPose();
    }

    /** UI-02's panel with everything it shows. */
    private static void drawFull(Pixels pixels, String engine) {
        GuiGraphics graphics = pixels.graphics();
        Font font = pixels.font();
        if (panel instanceof NavigationPanel.Readings readings) {
            drawReadings(pixels, readings, engine);
        } else if (panel instanceof NavigationPanel.Status status) {
            int width = Math.max(132, font.width(status.title().toUpperCase(Locale.ROOT)) + 2 * PADDING);
            width = Math.max(width, font.width(engine) + 2 * PADDING);
            beginCard(pixels, width, 48 + (engine.isEmpty() ? 0 : ROW_HEIGHT));
            drawHeader(pixels, status, width);
            graphics.drawString(font, status.message(), PADDING, 34, pixels.argb(Colour.SECONDARY), false);
            if (!engine.isEmpty()) {
                graphics.drawString(font, engine, PADDING, 34 + ROW_HEIGHT, pixels.argb(Colour.TEXT), false);
            }
            graphics.pose().popPose();
        }
    }

    private static void drawReadings(Pixels pixels, NavigationPanel.Readings readings, String engine) {
        GuiGraphics graphics = pixels.graphics();
        Font font = pixels.font();
        int secondary = pixels.argb(Colour.SECONDARY);
        int text = pixels.argb(Colour.TEXT);
        NavigationText values = readings.values();
        boolean narrow = graphics.guiWidth() < 360;
        int width = narrow ? 164 : 200;
        width = Math.max(width, font.width(NavigationText.POSITION) + 2 * PADDING);
        width = Math.max(width, 2 * (Math.max(font.width(values.altitude()), font.width(values.speed()))
                + PADDING + 10));
        width = Math.max(width, font.width(NavigationText.PERIOD) + font.width(values.period()) + 3 * PADDING);
        width = Math.max(width, font.width(NavigationText.FUEL) + font.width(values.fuel()) + 3 * PADDING);
        width = Math.max(width, font.width(engine) + 2 * PADDING);
        int right = width - PADDING;
        int middle = width / 2;
        int positionValueWidth = Math.max(font.width(values.z()),
                Math.max(font.width(values.x()), font.width(values.y())));
        boolean stackPosition = narrow
                || positionValueWidth + font.width(NavigationText.X) + PADDING > middle - 2 * PADDING;

        int height = stackPosition ? 164 : 153;
        beginCard(pixels, width, height + (engine.isEmpty() ? 0 : ROW_HEIGHT));
        drawHeader(pixels, readings, width);

        graphics.fill(PADDING, 33, middle - 2, 60, pixels.argb(Colour.GROUND));
        graphics.fill(middle + 2, 33, right, 60, pixels.argb(Colour.GROUND));
        graphics.drawString(font, NavigationText.ALTITUDE, PADDING + 4, 36, secondary, false);
        graphics.drawString(font, NavigationText.SPEED, middle + 6, 36, secondary, false);
        drawRight(graphics, font, values.altitude(), middle - 6, 48, text);
        drawRight(graphics, font, values.speed(), right - 4, 48, text);

        drawRow(pixels, NavigationText.APOAPSIS, values.apoapsis(), PADDING, right, 65);
        drawRow(pixels, NavigationText.PERIAPSIS, values.periapsis(), PADDING, right, 65 + ROW_HEIGHT);
        drawRow(pixels, NavigationText.PERIOD, values.period(), PADDING, right, 65 + 2 * ROW_HEIGHT);
        drawRow(pixels, NavigationText.FUEL, values.fuel(), PADDING, right, 65 + 3 * ROW_HEIGHT);

        graphics.fill(PADDING, 109, right, 110, pixels.argb(Colour.BORDER));
        graphics.drawString(font, NavigationText.POSITION, PADDING, 114, secondary, false);
        if (stackPosition) {
            drawRow(pixels, NavigationText.X, values.x(), PADDING, right, 126);
            drawRow(pixels, NavigationText.Y, values.y(), PADDING, right, 126 + ROW_HEIGHT);
        } else {
            drawRow(pixels, NavigationText.X, values.x(), PADDING, middle - PADDING, 126);
            drawRow(pixels, NavigationText.Y, values.y(), middle + PADDING, right, 126);
        }
        drawRow(pixels, NavigationText.Z, values.z(), PADDING, stackPosition ? right : middle - PADDING,
                126 + (stackPosition ? 2 : 1) * ROW_HEIGHT);
        if (!engine.isEmpty()) {
            graphics.drawString(font, engine, PADDING, height - 3, text, false);
        }
        graphics.pose().popPose();
    }

    private static void beginCard(Pixels pixels, int width, int height) {
        GuiGraphics graphics = pixels.graphics();
        graphics.pose().pushPose();
        graphics.pose().translate(MARGIN, MARGIN, 0);
        // Follow the game's GUI scale, shrinking only if the card would run outside the viewport.
        float scale = Math.min(1, Math.min((graphics.guiWidth() - 2f * MARGIN) / width,
                (graphics.guiHeight() - 2f * MARGIN) / height));
        graphics.pose().scale(scale, scale, 1);
        bounds = new MarkerLayout.Rect(MARGIN, MARGIN, MARGIN + Math.ceil(width * scale),
                MARGIN + Math.ceil(height * scale));
        pixels.box(0, 0, width, height, pixels.argb(Colour.ORBIT_PANEL));
        pixels.frame(0, 0, width, height, pixels.argb(Colour.BORDER));
    }

    private static void drawHeader(Pixels pixels, NavigationPanel content, int width) {
        GuiGraphics graphics = pixels.graphics();
        graphics.drawString(pixels.font(), content.title().toUpperCase(Locale.ROOT), PADDING, 8,
                pixels.argb(Colour.ACCENT), false);
        graphics.drawString(pixels.font(), "Craft " + content.craftId(), PADDING, 19,
                pixels.argb(Colour.SECONDARY), false);
        graphics.fill(PADDING, 29, width - PADDING, 30, pixels.argb(Colour.BORDER));
    }

    private static void drawRow(Pixels pixels, String label, String value, int left, int right, int y) {
        pixels.graphics().drawString(pixels.font(), label, left, y, pixels.argb(Colour.SECONDARY), false);
        drawRight(pixels.graphics(), pixels.font(), value, right, y, pixels.argb(Colour.TEXT));
    }

    private static void drawRight(GuiGraphics graphics, Font font, String value, int right, int y, int color) {
        graphics.drawString(font, value, right - font.width(value), y, color, false);
    }

    private NavigationHud() {}
}
