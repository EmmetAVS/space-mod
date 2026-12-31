package spacemod.client;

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
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.craft.FlightTelemetry;
import spacemod.instruments.Fuel;
import spacemod.instruments.NavigationPanel;
import spacemod.instruments.NavigationText;
import spacemod.space.SpaceDimension;

/** Read-only overlay for the local player's seat, using the sky's display time. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class NavigationHud {
    private static final int MARGIN = 8;
    private static final int PADDING = 8;
    private static final int ROW_HEIGHT = 11;
    private static final int BACKGROUND = 0xE517222E;
    private static final int INSET = 0xFF101923;
    private static final int BORDER = 0xFF354858;
    private static final int ACCENT = 0xFF83D8E7;
    private static final int LABEL = 0xFFB3C3D1;
    private static final int VALUE = 0xFFF4F8FB;

    /** Where this frame's card ends on the right, or 0 if none was drawn. */
    private static int cardRight;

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

    static int cardRight() {
        return cardRight;
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "navigation"), NavigationHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        cardRight = 0;
        if (seatedCraft == null || seatedCraft.isRemoved() || minecraft.player == null || minecraft.level == null
                || minecraft.level.dimension() != SpaceDimension.KEY || minecraft.player.getVehicle() != seatedCraft
                || minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }

        Font font = minecraft.font;
        Optional<FlightTelemetry> pilot = seatedCraft.seatOf(minecraft.player) == 0
                ? flight : Optional.empty();
        String engine = pilot.map(NavigationHud::engineText).orElse("");
        if (panel instanceof NavigationPanel.Readings readings) {
            drawReadings(graphics, font, readings, engine);
        } else if (panel instanceof NavigationPanel.Status status) {
            int width = Math.max(132, font.width(status.title().toUpperCase(Locale.ROOT)) + 2 * PADDING);
            width = Math.max(width, font.width(engine) + 2 * PADDING);
            beginCard(graphics, width, 48 + (engine.isEmpty() ? 0 : ROW_HEIGHT));
            drawHeader(graphics, font, status, width);
            graphics.drawString(font, status.message(), PADDING, 34, LABEL, false);
            if (!engine.isEmpty()) {
                graphics.drawString(font, engine, PADDING, 34 + ROW_HEIGHT, VALUE, false);
            }
            graphics.pose().popPose();
        }
    }

    private static void drawReadings(GuiGraphics graphics, Font font, NavigationPanel.Readings readings, String engine) {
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
        beginCard(graphics, width, height + (engine.isEmpty() ? 0 : ROW_HEIGHT));
        drawHeader(graphics, font, readings, width);

        graphics.fill(PADDING, 33, middle - 2, 60, INSET);
        graphics.fill(middle + 2, 33, right, 60, INSET);
        graphics.drawString(font, NavigationText.ALTITUDE, PADDING + 4, 36, LABEL, false);
        graphics.drawString(font, NavigationText.SPEED, middle + 6, 36, LABEL, false);
        drawRight(graphics, font, values.altitude(), middle - 6, 48, VALUE);
        drawRight(graphics, font, values.speed(), right - 4, 48, VALUE);

        drawRow(graphics, font, NavigationText.APOAPSIS, values.apoapsis(), PADDING, right, 65);
        drawRow(graphics, font, NavigationText.PERIAPSIS, values.periapsis(), PADDING, right, 65 + ROW_HEIGHT);
        drawRow(graphics, font, NavigationText.PERIOD, values.period(), PADDING, right, 65 + 2 * ROW_HEIGHT);
        drawRow(graphics, font, NavigationText.FUEL, values.fuel(), PADDING, right, 65 + 3 * ROW_HEIGHT);

        graphics.fill(PADDING, 109, right, 110, BORDER);
        graphics.drawString(font, NavigationText.POSITION, PADDING, 114, LABEL, false);
        if (stackPosition) {
            drawRow(graphics, font, NavigationText.X, values.x(), PADDING, right, 126);
            drawRow(graphics, font, NavigationText.Y, values.y(), PADDING, right, 126 + ROW_HEIGHT);
        } else {
            drawRow(graphics, font, NavigationText.X, values.x(), PADDING, middle - PADDING, 126);
            drawRow(graphics, font, NavigationText.Y, values.y(), middle + PADDING, right, 126);
        }
        drawRow(graphics, font, NavigationText.Z, values.z(), PADDING, stackPosition ? right : middle - PADDING,
                126 + (stackPosition ? 2 : 1) * ROW_HEIGHT);
        if (!engine.isEmpty()) {
            graphics.drawString(font, engine, PADDING, height - 3, VALUE, false);
        }
        graphics.pose().popPose();
    }

    private static String engineText(FlightTelemetry flight) {
        String status;
        if (flight.fuelKg() == 0) {
            status = "Out of fuel";
        } else if (!flight.engineEnabled()) {
            status = "Off";
        } else {
            status = flight.thrusting() ? "Firing" : "Idle";
        }
        return "Throttle " + Math.round(flight.throttle() * 100) + "% · " + status;
    }

    private static void beginCard(GuiGraphics graphics, int width, int height) {
        graphics.pose().pushPose();
        graphics.pose().translate(MARGIN, MARGIN, 0);
        // Follow the game's GUI scale, shrinking only if the card would run outside the viewport.
        float scale = Math.min(1, Math.min((graphics.guiWidth() - 2f * MARGIN) / width,
                (graphics.guiHeight() - 2f * MARGIN) / height));
        graphics.pose().scale(scale, scale, 1);
        cardRight = MARGIN + (int) Math.ceil(width * scale);
        graphics.fill(0, 0, width, height, BACKGROUND);
        graphics.fill(0, 0, width, 1, ACCENT);
        graphics.fill(0, 1, 1, height, BORDER);
        graphics.fill(width - 1, 1, width, height, BORDER);
        graphics.fill(0, height - 1, width, height, BORDER);
    }

    private static void drawHeader(GuiGraphics graphics, Font font, NavigationPanel content, int width) {
        graphics.drawString(font, content.title().toUpperCase(Locale.ROOT), PADDING, 8, ACCENT, false);
        graphics.drawString(font, "Craft " + content.craftId(), PADDING, 19, LABEL, false);
        graphics.fill(PADDING, 29, width - PADDING, 30, BORDER);
    }

    private static void drawRow(GuiGraphics graphics, Font font, String label, String value,
            int left, int right, int y) {
        graphics.drawString(font, label, left, y, LABEL, false);
        drawRight(graphics, font, value, right, y, VALUE);
    }

    private static void drawRight(GuiGraphics graphics, Font font, String value, int right, int y, int color) {
        graphics.drawString(font, value, right - font.width(value), y, color, false);
    }

    private NavigationHud() {}
}
