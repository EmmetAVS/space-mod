package spacemod.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import spacemod.InstrumentConfig;
import spacemod.SpaceMod;
import spacemod.client.craft.PilotKeys;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Vec;
import spacemod.instruments.LostLines;
import spacemod.instruments.MarkerLayout;
import spacemod.instruments.PanelSize;
import spacemod.instruments.ScreenMarker;
import spacemod.instruments.TargetReadout;
import spacemod.instruments.TargetText;
import spacemod.instruments.Theme.Colour;
import spacemod.instruments.TrackedSet;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.target.ContactLost;
import spacemod.target.TargetUpdate;

/** The pilot's markers and tracking panel (UI-06 R7), from what the server last sent. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class TrackingHud {
    private static final int MARGIN = 8;
    private static final int PANEL_WIDTH = 128;
    /** How far the advance of a value by its velocity is trusted. */
    private static final double MOST_SECONDS = 0.5;
    /** A drawn entity this near to where the server says the contact is, is the contact. */
    private static final double DRAWN_WITHIN = 32;
    /** Seconds by which drawn entities may trail behind, at the contact's speed. */
    private static final double DRAWN_LAG = 0.3;
    private static final double LOOKED_AT = 16;
    private static final String LOST_MARK = "LOST";

    private static final TargetUpdate NOTHING = new TargetUpdate(List.of(), -1);
    private static TargetUpdate latest = NOTHING;
    private static MarkerLayout layout = new MarkerLayout();
    private static final LostLines LOST = new LostLines();
    private static Matrix4f projection;
    private static Vec3 camera;

    static {
        TargetUpdate.onReceived = message -> latest = message;
        ContactLost.onReceived = message -> LOST.add(message.channel(), message.name());
    }

    /** One line of a label: with its channel's number if {@code channel} is not -1. */
    private record Line(int channel, String text, int colour) {}

    /** The channel the contact is tracked on, or -1. */
    static int channelOf(UUID id) {
        return latest.tracked().stream().filter(t -> t.content().id().equals(id))
                .mapToInt(TargetUpdate.Tracked::channel).findFirst().orElse(-1);
    }

    static int primaryChannel() {
        return latest.primary();
    }

    static int trackedCount() {
        return latest.tracked().size();
    }

    /** The separation at the frame being drawn. */
    static Vector3 separation(TargetUpdate.Content contact, float partial) {
        double seconds = SkyState.hasTime()
                ? Math.clamp((SkyState.timeAt(partial) - contact.t()) / 1e6, -MOST_SECONDS, MOST_SECONDS) : 0;
        return contact.separation().plus(contact.relativeVelocity().scale(seconds));
    }

    private static void forget() {
        latest = NOTHING;
        layout = new MarkerLayout();
        LOST.clear();
    }

    /** Whether the panel is there to be seen, which the computer and other screens but chat cover. */
    private static boolean seen(Minecraft minecraft) {
        return PilotKeys.pilotedCraft(minecraft.player) != null && !minecraft.options.hideGui
                && !minecraft.getDebugOverlay().showDebugScreen()
                && (minecraft.screen == null || minecraft.screen instanceof ChatScreen);
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.level.dimension() != SpaceDimension.KEY) {
            forget();
        } else if (minecraft.player == null || !minecraft.player.isAlive()) {
            LOST.clear();
        } else {
            LOST.tick(seen(minecraft));
        }
    }

    // A respawn, should it come before a tick has seen the death.
    @SubscribeEvent
    static void onRespawn(ClientPlayerNetworkEvent.Clone event) {
        LOST.clear();
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
    }

    // The view of the frame being drawn, for the layer that follows.
    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            projection = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
            camera = event.getCamera().getPosition();
        }
    }

    @SubscribeEvent
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "tracking"), TrackingHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        CraftEntity craft = PilotKeys.pilotedCraft(minecraft.player);
        if (latest.tracked().isEmpty() && LOST.lines().isEmpty() || craft == null || minecraft.options.hideGui
                || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }
        float partial = deltaTracker.getGameTimeDeltaPartialTick(true);
        Pixels pixels = new Pixels(graphics, minecraft.font, Themes.current());
        // One set of numbers for the panel and the markers.
        Map<Integer, Vector3> separations = new HashMap<>();
        latest.tracked().forEach(t -> separations.put(t.channel(), separation(t.content(), partial)));
        graphics.drawManaged(() -> {
            PanelSize size = InstrumentConfig.SIZE.get();
            MarkerLayout.Rect panel = panelBounds(pixels, size, separations);
            if (minecraft.screen == null && projection != null && !latest.tracked().isEmpty()) {
                drawMarkers(pixels, craft, separations, panel, partial);
            }
            drawPanel(pixels, size, separations, panel);
        });
    }

    private static TargetReadout readout(TargetUpdate.Tracked tracked, Map<Integer, Vector3> separations) {
        return TargetReadout.of(separations.get(tracked.channel()), tracked.content().relativeVelocity());
    }

    // The tracking panel.

    private static String minimisedClosing(TargetReadout readout) {
        return TargetText.closing(readout.closingSpeed()) + " m/s";
    }

    private static TargetUpdate.Tracked primary() {
        return latest.tracked().stream().filter(t -> t.channel() == latest.primary()).findFirst().orElse(null);
    }

    /** A LOST line's chip, name and mark, uncut. */
    private static int lostWidth(Pixels pixels, LostLines.Line line) {
        return 4 + 9 + 4 + pixels.font().width(TargetText.shortName(line.name())) + 8
                + pixels.font().width(LOST_MARK) + 4;
    }

    private static int panelWidth(Pixels pixels, PanelSize size, Map<Integer, Vector3> separations) {
        if (size != PanelSize.MINIMISED) {
            return PANEL_WIDTH;
        }
        int width = 0;
        if (primary() != null) {
            TargetReadout readout = readout(primary(), separations);
            width = 4 + 9 + 4 + pixels.font().width(TargetText.distance(readout.distance())) + 8
                    + pixels.font().width(minimisedClosing(readout)) + 4;
        }
        for (LostLines.Line line : LOST.lines()) {
            width = Math.max(width, lostWidth(pixels, line));
        }
        return width;
    }

    private static int panelHeight(PanelSize size) {
        int lost = LOST.lines().size() * 11;
        if (size == PanelSize.MINIMISED) {
            return (primary() == null ? 3 : 14) + lost;
        }
        return 17 + latest.tracked().size() * 11 + (primary() == null ? 0 : 11) + lost;
    }

    /** A contact that is gone: its channel's number only outlined, its name dimmed and marked. */
    private static void lostLine(Pixels pixels, LostLines.Line line, int y, int width) {
        int colour = pixels.theme().channel(line.channel());
        pixels.frame(4, y, 9, 9, colour);
        pixels.middle(Integer.toString(line.channel() + 1), 9, y, colour);
        int room = width - 16 - 8 - pixels.font().width(LOST_MARK);
        pixels.text(pixels.cut(TargetText.shortName(line.name()), room), 17, y,
                pixels.argb(Colour.SECONDARY));
        pixels.right(LOST_MARK, width - 4, y, pixels.argb(Colour.TEXT));
    }

    /** Top right, made smaller if the window leaves it no room beside the orbit panel. */
    private static MarkerLayout.Rect panelBounds(Pixels pixels, PanelSize size, Map<Integer, Vector3> separations) {
        int width = panelWidth(pixels, size, separations);
        int screen = pixels.graphics().guiWidth();
        double left = NavigationHud.panel() == null ? 0 : NavigationHud.panel().x1();
        double scale = Math.min(1, (screen - left - 2 * MARGIN) / width);
        return new MarkerLayout.Rect(screen - MARGIN - width * scale, MARGIN, screen - MARGIN,
                MARGIN + panelHeight(size) * scale);
    }

    private static void drawPanel(Pixels pixels, PanelSize size, Map<Integer, Vector3> separations,
            MarkerLayout.Rect bounds) {
        int width = panelWidth(pixels, size, separations);
        int height = panelHeight(size);
        float scale = (float) ((bounds.x1() - bounds.x0()) / width);
        GuiGraphics graphics = pixels.graphics();
        graphics.pose().pushPose();
        graphics.pose().translate(bounds.x0(), bounds.y0(), 0);
        graphics.pose().scale(scale, scale, 1);
        pixels.box(0, 0, width, height, pixels.argb(Colour.TRACKING_PANEL));
        pixels.frame(0, 0, width, height, pixels.argb(Colour.BORDER));
        if (size == PanelSize.MINIMISED) {
            TargetUpdate.Tracked primary = primary();
            if (primary != null) {
                TargetReadout readout = readout(primary, separations);
                pixels.chip(4, 2, primary.channel());
                pixels.text(TargetText.distance(readout.distance()), 17, 2, pixels.argb(Colour.TEXT));
                pixels.right(minimisedClosing(readout), width - 4, 2, pixels.argb(Colour.SECONDARY));
            }
            int y = primary == null ? 2 : 13;
            for (LostLines.Line line : LOST.lines()) {
                lostLine(pixels, line, y, width);
                y += 11;
            }
        } else {
            pixels.text("TRACKING", 4, 3, pixels.argb(Colour.SECONDARY));
            pixels.right(latest.tracked().size() + "/" + TrackedSet.CHANNELS, width - 4, 3,
                    pixels.argb(Colour.SECONDARY));
            int y = 14;
            for (TargetUpdate.Tracked tracked : latest.tracked()) {
                boolean primary = tracked.channel() == latest.primary();
                TargetReadout readout = readout(tracked, separations);
                if (primary) {
                    pixels.box(1, y, width - 2, 22, pixels.argb(Colour.SELECTED));
                    pixels.box(1, y, 1, 22, pixels.argb(Colour.ACCENT));
                }
                pixels.chip(4, y + 1, tracked.channel());
                String distance = TargetText.distance(readout.distance());
                String name = TargetText.shortName(tracked.content().name());
                pixels.text(pixels.cut(name, width - 16 - 8 - pixels.font().width(distance)), 16, y + 1,
                        pixels.argb(primary ? Colour.TEXT : Colour.SECONDARY));
                pixels.right(distance, width - 4, y + 1, pixels.argb(Colour.TEXT));
                if (primary) {
                    pixels.text("closing " + minimisedClosing(readout), 16, y + 11, pixels.argb(Colour.SECONDARY));
                }
                y += primary ? 22 : 11;
            }
            for (LostLines.Line line : LOST.lines()) {
                lostLine(pixels, line, y + 1, width);
                y += 11;
            }
        }
        graphics.pose().popPose();
    }

    // Markers, their labels and the pointers at the edge.

    private static void drawMarkers(Pixels pixels, CraftEntity own, Map<Integer, Vector3> separations,
            MarkerLayout.Rect panel, float partial) {
        Minecraft minecraft = Minecraft.getInstance();
        int width = pixels.graphics().guiWidth();
        int height = pixels.graphics().guiHeight();
        Map<Integer, List<Line>> lines = new HashMap<>();
        List<MarkerLayout.Item> items = new ArrayList<>();
        for (TargetUpdate.Tracked tracked : latest.tracked()) {
            int channel = tracked.channel();
            boolean primary = channel == latest.primary();
            Vector3 towards = towards(own, tracked.content(), separations.get(channel), partial);
            double length = towards.norm();
            if (length == 0) {
                continue;
            }
            // Only the direction matters; at a fixed length neither the far plane nor float has a say.
            Vector3 at = towards.scale(100 / length);
            Vector4f clip = projection.transform(new Vector4f((float) at.x(), (float) at.y(), (float) at.z(), 1));
            ScreenMarker marker = ScreenMarker.of(clip.x, clip.y, clip.w, width, height, MarkerLayout.reach(false));
            boolean looked = marker.onScreen()
                    && Math.hypot(marker.x() - width / 2.0, marker.y() - height / 2.0) <= LOOKED_AT;
            TargetReadout readout = readout(tracked, separations);
            String distance = TargetText.distance(readout.distance());
            String name = TargetText.shortName(tracked.content().name());
            int text = pixels.argb(Colour.TEXT);
            int secondary = pixels.argb(Colour.SECONDARY);
            List<Line> rows = primary || looked
                    ? List.of(new Line(channel, name, text),
                            new Line(-1, primary && marker.onScreen()
                                    ? distance + "  " + minimisedClosing(readout) : distance, secondary))
                    : List.of(new Line(channel, distance, secondary));
            lines.put(channel, rows);
            int wide = rows.stream().mapToInt(l -> pixels.font().width(l.text()) + (l.channel() < 0 ? 0 : 11))
                    .max().orElse(0);
            items.add(new MarkerLayout.Item(channel, primary, marker, wide + 3, rows.size() * 10 + 2));
        }

        List<MarkerLayout.Rect> solid = new ArrayList<>();
        if (NavigationHud.panel() != null) {
            solid.add(NavigationHud.panel());
        }
        solid.add(panel);
        // The hotbar with the off-hand slot, and in survival the bars above it.
        int bars = minecraft.gameMode != null && minecraft.gameMode.canHurtPlayer() ? 50 : 23;
        solid.add(new MarkerLayout.Rect(width / 2.0 - 120, height - bars, width / 2.0 + 120, height));
        solid.add(MarkerLayout.Rect.around(width / 2.0, height / 2.0, 6));
        MarkerLayout.Result result = layout.place(width, height, solid, items);

        // The primary's last, on top.
        items.stream().filter(item -> item.at().onScreen()).sorted((a, b) -> Boolean.compare(a.primary(),
                b.primary())).forEach(item -> marker(pixels, item));
        for (MarkerLayout.Label label : result.labels()) {
            if (label.leader() != null) {
                double[] l = label.leader();
                pixels.line(l[0], l[1], l[2], l[3], pixels.argb(Colour.SECONDARY), 1, 1);
            }
            int x = (int) label.box().x0();
            int y = (int) label.box().y0();
            pixels.box(x, y, (int) (label.box().x1() - x), (int) (label.box().y1() - y),
                    pixels.argb(Colour.LABEL_BACKING));
            for (int channel : label.channels()) {
                int row = y + 1;
                for (Line line : lines.get(channel)) {
                    int left = x + 2;
                    if (line.channel() >= 0) {
                        pixels.chip(left, row, line.channel());
                        left += 11;
                    }
                    pixels.shadowed(line.text(), left, row, line.colour());
                    row += 10;
                }
                y += lines.get(channel).size() * 10 + 2;
            }
        }
        for (MarkerLayout.Pointer pointer : result.pointers()) {
            pointer(pixels, pointer, pointer.channel() == latest.primary() ? 6 : 4);
        }
    }

    private static void marker(Pixels pixels, MarkerLayout.Item item) {
        double x = item.at().x();
        double y = item.at().y();
        int colour = pixels.theme().channel(item.channel());
        int edge = pixels.argb(Colour.MARKER_EDGE);
        if (item.primary()) {
            pixels.diamond(x, y, 7, edge, true);
            pixels.diamond(x, y, 4, edge, true);
            pixels.diamond(x, y, 6, colour, true);
            pixels.diamond(x, y, 5, colour, true);
            for (int[] by : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {1, 1}}) {
                pixels.brackets(x + by[0], y + by[1], 11, edge);
            }
            pixels.brackets(x, y, 11, pixels.argb(Colour.TEXT));
        } else {
            pixels.diamond(x, y, 4, edge, true);
            pixels.diamond(x, y, 2, edge, true);
            pixels.diamond(x, y, 3, colour, true);
        }
    }

    /** A pixel triangle pointing one of eight ways, with a dark edge. */
    private static void pointer(Pixels pixels, MarkerLayout.Pointer pointer, int size) {
        double turned = Math.round(pointer.angle() / (Math.PI / 4)) * (Math.PI / 4);
        int dx = (int) Math.round(Math.cos(turned));
        int dy = (int) Math.round(Math.sin(turned));
        int x = (int) Math.round(pointer.x());
        int y = (int) Math.round(pointer.y());
        int n = dx != 0 && dy != 0 ? size + 2 : size;
        int edge = pixels.argb(Colour.MARKER_EDGE);
        wedge(pixels, x - 1, y, dx, dy, n, edge);
        wedge(pixels, x + 1, y, dx, dy, n, edge);
        wedge(pixels, x, y - 1, dx, dy, n, edge);
        wedge(pixels, x, y + 1, dx, dy, n, edge);
        wedge(pixels, x, y, dx, dy, n, pixels.theme().channel(pointer.channel()));
    }

    private static void wedge(Pixels pixels, int x, int y, int dx, int dy, int n, int colour) {
        for (int i = 0; i <= n; i++) {
            if (dx != 0 && dy != 0) {
                int length = n - i + 1;
                int tip = x + dx * 3;
                pixels.box(dx > 0 ? tip - length + 1 : tip, y + dy * 3 - dy * i, length, 1, colour);
            } else if (dx != 0) {
                pixels.box(x + dx * (3 - i), y - i, 1, 2 * i + 1, colour);
            } else {
                pixels.box(x - i, y + dy * (3 - i), 2 * i + 1, 1, colour);
            }
        }
    }

    /** From the camera to the contact: to what is drawn of it, or else along the separation. */
    private static Vector3 towards(CraftEntity own, TargetUpdate.Content contact, Vector3 separation,
            float partial) {
        Vec3 drawn = drawn(contact, partial);
        if (drawn != null) {
            Vec centre = own.pose(partial).position();
            Vector3 apart = new Vector3(drawn.x - centre.x(), drawn.y - centre.y(), drawn.z - centre.z());
            // The same place in Minecraft can stand for another place in space.
            if (apart.minus(separation).norm()
                    <= DRAWN_WITHIN + DRAWN_LAG * contact.relativeVelocity().norm()) {
                return new Vector3(drawn.x - camera.x, drawn.y - camera.y, drawn.z - camera.z);
            }
        }
        return separation;
    }

    /** Where the client draws the middle of the contact, or null if it does not have it. */
    private static Vec3 drawn(TargetUpdate.Content contact, float partial) {
        Minecraft minecraft = Minecraft.getInstance();
        if (contact.player()) {
            Player player = minecraft.level.getPlayerByUUID(contact.id());
            return player == null ? null : player.getPosition(partial).add(0, player.getBbHeight() / 2, 0);
        }
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof CraftEntity craft && craft.craftId().equals(contact.id())) {
                Vec at = craft.pose(partial).position();
                return new Vec3(at.x(), at.y(), at.z());
            }
        }
        return null;
    }

    private TrackingHud() {}
}
