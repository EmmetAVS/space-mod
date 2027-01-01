package spacemod.client;

import com.mojang.blaze3d.platform.Window;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import spacemod.client.craft.PilotKeys;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Quat;
import spacemod.instruments.MarkerLayout.Rect;
import spacemod.instruments.RadarGeometry;
import spacemod.instruments.RelativeDirection;
import spacemod.instruments.TargetReadout;
import spacemod.instruments.TargetText;
import spacemod.instruments.Theme.Colour;
import spacemod.instruments.TrackedSet;
import spacemod.orbit.Vector3;
import spacemod.target.ComputerRequest;
import spacemod.target.ContactList;
import spacemod.target.TargetUpdate;

/**
 * The navigation computer (UI-06 R3 to R5): a radar and a list of the contacts that the server
 * sends, on a grid of 427×240 drawn at a whole multiple. The order of the rows changes only when the
 * pilot asks. What is selected is the client's own; what is tracked is the server's.
 */
public final class NavigationComputerScreen extends Screen {
    private static final int WIDTH = 427;
    private static final int HEIGHT = 240;
    private static final int ROWS = 10;
    private static final int LIST_X = 202;
    private static final int LIST_WIDTH = 218;
    private static final int LIST_Y = 37;
    private static final double[] RANGES = {RadarGeometry.ALL, 1000, 10_000, 100_000};

    static {
        ContactList.onReceived = message -> {
            if (Minecraft.getInstance().screen instanceof NavigationComputerScreen screen) {
                screen.receive(message.contacts());
            }
        };
    }

    /** A place on the grid that takes a click. */
    private record Hit(Rect area, Runnable action) {}

    /** A contact as this frame shows it. */
    private record View(TargetUpdate.Content content, TargetReadout readout, RelativeDirection direction,
            int channel) {}

    private final KeyMapping key;
    private final CraftEntity craft;
    private final List<UUID> order = new ArrayList<>();
    private final Map<UUID, TargetUpdate.Content> contacts = new HashMap<>();
    private final List<Hit> hits = new ArrayList<>();
    private final RadarDrawing radar = new RadarDrawing();
    private double range = RadarGeometry.ALL;
    private double wheel;
    private int first;
    private UUID selected;
    private boolean received;
    private boolean opened;
    /** The grid's size and place in window pixels. */
    private double scale = 1;
    private double left;
    private double top;

    public NavigationComputerScreen(KeyMapping key, CraftEntity craft) {
        super(Component.literal("Navigation computer"));
        this.key = key;
        this.craft = craft;
    }

    @Override
    protected void init() {
        // Again after a resize, which must not open anew.
        if (!opened) {
            opened = true;
            send(ComputerRequest.Action.OPEN, null);
        }
    }

    private void send(ComputerRequest.Action action, UUID target) {
        PacketDistributor.sendToServer(new ComputerRequest(craft.getId(), action, Optional.ofNullable(target)));
    }

    private void receive(List<TargetUpdate.Content> latest) {
        contacts.clear();
        latest.forEach(contact -> contacts.put(contact.id(), contact));
        order.removeIf(id -> !contacts.containsKey(id));
        latest.stream().map(TargetUpdate.Content::id).filter(id -> !order.contains(id)).forEach(order::add);
        if (!received) {
            received = true;
            sort();
        }
        if (selected == null || !contacts.containsKey(selected)) {
            // The primary, or else the nearest.
            selected = order.stream().filter(id -> TrackingHud.channelOf(id) >= 0
                            && TrackingHud.channelOf(id) == TrackingHud.primaryChannel()).findFirst()
                    .orElseGet(() -> order.stream()
                            .min(Comparator.comparingDouble(id -> contacts.get(id).separation().norm()))
                            .orElse(null));
        }
    }

    private void sort() {
        order.sort(Comparator.comparingDouble(id -> contacts.get(id).separation().norm()));
        first = 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        CraftEntity piloted = PilotKeys.pilotedCraft(minecraft.player);
        if (piloted == null || piloted.getId() != craft.getId()) {
            onClose();
        }
    }

    @Override
    public void removed() {
        if (minecraft.getConnection() != null) {
            send(ComputerRequest.Action.CLOSE, null);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (key.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private double gridX(double guiX) {
        return (guiX * minecraft.getWindow().getGuiScale() - left) / scale;
    }

    private double gridY(double guiY) {
        return (guiY * minecraft.getWindow().getGuiScale() - top) / scale;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (key.matchesMouse(button)) {
            onClose();
            return true;
        }
        if (button != 0) {
            return false;
        }
        double x = gridX(mouseX);
        double y = gridY(mouseY);
        Rect click = new Rect(x, y, x + 0.01, y + 0.01);
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (hits.get(i).area().overlaps(click)) {
                hits.get(i).action().run();
                return true;
            }
        }
        if (x < 198 && y >= 37 && y < 218) {
            UUID there = radar.at(x, y, selected);
            if (there != null) {
                selected = there;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double x = gridX(mouseX);
        double y = gridY(mouseY);
        if (y < 25 || y >= 218) {
            return false;
        }
        // A touchpad scrolls in small parts.
        wheel += scrollY;
        int steps = (int) wheel;
        wheel -= steps;
        if (x < 198) {
            range = RadarGeometry.step(range, -Integer.signum(steps));
        } else {
            first = Math.clamp(first - steps, 0, Math.max(0, order.size() - ROWS));
        }
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Window window = minecraft.getWindow();
        double fit = Math.min(window.getWidth() / (double) WIDTH, window.getHeight() / (double) HEIGHT);
        // Whole, so that lines and text are sharp; a window too small shrinks it.
        scale = fit >= 1 ? Math.floor(fit) : fit;
        left = Math.floor((window.getWidth() - WIDTH * scale) / 2);
        top = Math.floor((window.getHeight() - HEIGHT * scale) / 2);
        Pixels g = new Pixels(graphics, font, Themes.current());
        graphics.fill(0, 0, width, height, g.argb(Colour.GROUND));
        double gui = window.getGuiScale();
        graphics.pose().pushPose();
        graphics.pose().translate(left / gui, top / gui, 0);
        graphics.pose().scale((float) (scale / gui), (float) (scale / gui), 1);
        graphics.drawManaged(() -> draw(g, partialTick));
        graphics.pose().popPose();
    }

    private void draw(Pixels g, float partial) {
        hits.clear();
        Quat attitude = craft.pose(partial).rotation();
        List<View> views = order.stream().map(id -> view(contacts.get(id), attitude, partial)).toList();
        View chosen = views.stream().filter(v -> v.content().id().equals(selected)).findFirst().orElse(null);
        chrome(g, views);
        radar.draw(g, views.stream().map(v -> new RadarDrawing.Contact(v.content().id(), v.direction(),
                v.channel(), primary(v), v.content().id().equals(selected))).toList(), range);
        list(g, views);
        details(g, chosen, views.stream().filter(this::primary).findFirst().orElse(null));
    }

    private View view(TargetUpdate.Content content, Quat attitude, float partial) {
        Vector3 separation = TrackingHud.separation(content, partial);
        return new View(content, TargetReadout.of(separation, content.relativeVelocity()),
                RelativeDirection.of(separation, content.relativeVelocity(), attitude),
                TrackingHud.channelOf(content.id()));
    }

    private boolean primary(View view) {
        return view.channel() >= 0 && view.channel() == TrackingHud.primaryChannel();
    }

    private void button(Pixels g, int x, int y, int width, String label, boolean on, Runnable action) {
        g.box(x, y, width, 12, g.argb(on ? Colour.SELECTED : Colour.PANEL));
        g.frame(x, y, width, 12, g.argb(on ? Colour.ACCENT : Colour.BORDER));
        g.middle(label, x + width / 2.0, y + 1, g.argb(on ? Colour.ACCENT : Colour.TEXT));
        if (action != null) {
            hits.add(new Hit(new Rect(x, y, x + width, y + 12), action));
        }
    }

    private void chrome(Pixels g, List<View> views) {
        int border = g.argb(Colour.BORDER);
        g.frame(4, 4, WIDTH - 8, HEIGHT - 8, border);
        int mark = g.argb(Colour.RING);
        for (int x : new int[] {4, WIDTH - 16}) {
            for (int y : new int[] {4, HEIGHT - 16}) {
                g.box(x, y < HEIGHT / 2 ? y : y + 10, 12, 2, mark);
                g.box(x < WIDTH / 2 ? x : x + 10, y, 2, 12, mark);
            }
        }
        g.text("NAV COMPUTER", 12, 10, g.argb(Colour.ACCENT));
        g.text("CRAFT " + craft.shortId(), 96, 10, g.argb(Colour.SECONDARY));
        button(g, 290, 8, 52, "TRACK", true, null);
        g.frame(345, 8, 72, 12, border);
        g.middle("MAP offline", 381, 9, g.argb(Colour.SECONDARY));
        g.box(8, 22, WIDTH - 16, 1, border);
        g.box(8, 218, WIDTH - 16, 1, border);
        g.box(198, 25, 1, 191, border);
        int tracked = TrackingHud.trackedCount();
        g.text(tracked + " of " + TrackedSet.CHANNELS + " tracked"
                + (tracked == TrackedSet.CHANNELS ? ", all in use" : "") + " · " + views.size() + " contacts",
                12, 224, g.argb(Colour.SECONDARY));
        button(g, 277, 222, 34, "SORT", false, this::sort);
        button(g, 315, 222, 62, "CLEAR ALL", false, () -> send(ComputerRequest.Action.CLEAR, null));
        button(g, 381, 222, 34, "CLOSE", false, this::onClose);
        for (int i = 0; i < RANGES.length; i++) {
            double to = RANGES[i];
            button(g, 10 + i * 43, 25, 41, to == RadarGeometry.ALL ? "ALL" : RadarGeometry.length(to),
                    range == to, () -> range = to);
        }
    }

    private void toggle(UUID id) {
        selected = id;
        send(TrackingHud.channelOf(id) >= 0 ? ComputerRequest.Action.UNMARK : ComputerRequest.Action.MARK, id);
    }

    /** The channel's number in its colour, or an empty box. */
    private static void box(Pixels g, int x, int y, int channel) {
        if (channel >= 0) {
            g.chip(x, y, channel);
        } else {
            g.frame(x + 1, y + 1, 7, 7, g.argb(Colour.BORDER));
        }
    }

    private void list(Pixels g, List<View> views) {
        int secondary = g.argb(Colour.SECONDARY);
        int distanceRight = LIST_X + LIST_WIDTH - 74;
        int closingRight = LIST_X + LIST_WIDTH - 5;
        g.text("CONTACT", LIST_X + 14, 27, secondary);
        g.right("DISTANCE", distanceRight, 27, secondary);
        g.right("CLOSE m/s", closingRight, 27, secondary);
        if (views.isEmpty()) {
            g.text(received ? "No contacts" : "Waiting for contacts", LIST_X + 14, LIST_Y + 1, secondary);
            return;
        }
        int most = Math.max(0, views.size() - ROWS);
        first = Math.min(first, most);
        for (int i = 0; i < Math.min(ROWS, views.size()); i++) {
            View view = views.get(first + i);
            UUID id = view.content().id();
            int y = LIST_Y + i * 12;
            if (id.equals(selected)) {
                g.box(LIST_X, y, LIST_WIDTH - 4, 11, g.argb(Colour.SELECTED));
            }
            if (primary(view)) {
                g.brackets(LIST_X + 6, y + 5, 6, g.argb(Colour.TEXT));
            }
            box(g, LIST_X + 2, y + 1, view.channel());
            String[] distance = TargetText.distanceParts(view.readout().distance());
            int nameRoom = distanceRight - g.font().width(distance[0]) - 4 - (LIST_X + 14);
            g.text(g.cut(view.content().name(), nameRoom), LIST_X + 14, y + 1,
                    view.channel() >= 0 ? g.theme().channel(view.channel()) : g.argb(Colour.TEXT));
            g.right(distance[0], distanceRight, y + 1, g.argb(Colour.TEXT));
            g.text(distance[1], distanceRight + 2, y + 1, secondary);
            String closing = TargetText.closing(view.readout().closingSpeed());
            g.right(closing, closingRight, y + 1, closing.startsWith("-") ? secondary : g.argb(Colour.TEXT));
            hits.add(new Hit(new Rect(LIST_X + 12, y, LIST_X + LIST_WIDTH - 4, y + 12), () -> selected = id));
            hits.add(new Hit(new Rect(LIST_X, y, LIST_X + 12, y + 12), () -> toggle(id)));
        }
        if (most > 0) {
            int height = ROWS * 12;
            int thumb = Math.max(8, Math.round((float) height * ROWS / views.size()));
            int x = LIST_X + LIST_WIDTH - 3;
            g.box(x, LIST_Y, 2, height, g.argb(Colour.PANEL));
            g.box(x, LIST_Y + Math.round((float) (height - thumb) * first / most), 2, thumb, g.argb(Colour.RING));
            hits.add(new Hit(new Rect(x - 1, LIST_Y, x + 4, LIST_Y + height / 2),
                    () -> first = Math.max(0, first - ROWS)));
            hits.add(new Hit(new Rect(x - 1, LIST_Y + height / 2, x + 4, LIST_Y + height),
                    () -> first = Math.min(most, first + ROWS)));
        }
    }

    private void pair(Pixels g, int x, int y, String name, String value) {
        g.text(name, x, y, g.argb(Colour.SECONDARY));
        g.text(value, x + g.font().width(name + " "), y, g.argb(Colour.TEXT));
    }

    private void details(Pixels g, View view, View primary) {
        int x = LIST_X;
        int y = 159;
        g.box(x, y, LIST_WIDTH, 57, g.argb(Colour.PANEL));
        g.frame(x, y, LIST_WIDTH, 57, g.argb(Colour.BORDER));
        aim(g, x + LIST_WIDTH - 22, y + 36, primary);
        if (view == null) {
            return;
        }
        UUID id = view.content().id();
        box(g, x + 4, y + 3, view.channel());
        g.text(g.cut(view.content().name(), LIST_WIDTH - 112), x + 16, y + 3,
                view.channel() >= 0 ? g.theme().channel(view.channel()) : g.argb(Colour.TEXT));
        button(g, x + LIST_WIDTH - 92, y + 2, 40, view.channel() >= 0 ? "UNMARK" : "MARK", false, () -> toggle(id));
        button(g, x + LIST_WIDTH - 50, y + 2, 46, "PRIMARY", primary(view),
                primary(view) ? null : () -> send(ComputerRequest.Action.PRIMARY, id));
        int second = x + 96;
        RelativeDirection to = view.direction();
        pair(g, x + 4, y + 18, "DIST", TargetText.distance(view.readout().distance()));
        pair(g, x + 4, y + 31, "CLOSE", TargetText.closing(view.readout().closingSpeed()));
        pair(g, x + 4, y + 44, "REL", String.format(java.util.Locale.ROOT, "%,.1f m/s", to.relativeSpeed()));
        pair(g, second, y + 18, "BRG", to.bearingText());
        pair(g, second, y + 31, "ELEV", to.elevationText());
        pair(g, second, y + 44, "OFF NOSE", to.offNoseText());
    }

    /** Which way to turn for the primary: the centre dead ahead, the inner ring 90° off, the edge behind. */
    private static void aim(Pixels g, int x, int y, View primary) {
        int r = 17;
        for (int ring : new int[] {r, r / 2}) {
            List<double[]> points = new ArrayList<>();
            for (int a = 0; a < 360; a += 2) {
                points.add(new double[] {x + ring * Math.cos(Math.toRadians(a)),
                    y + ring * Math.sin(Math.toRadians(a))});
            }
            g.dots(points, g.argb(ring == r ? Colour.RING : Colour.NEAR_EDGE));
        }
        g.box(x - 3, y, 7, 1, g.argb(Colour.RING));
        g.box(x, y - 3, 1, 7, g.argb(Colour.RING));
        if (primary == null) {
            return;
        }
        RelativeDirection to = primary.direction();
        double out = Math.min(1, to.offNose() / 180) * (r - 1);
        double across = Math.hypot(to.right(), to.up());
        // Straight behind has no side: down.
        double right = across < 1e-6 ? 0 : to.right() / across;
        double up = across < 1e-6 ? -1 : to.up() / across;
        g.diamond(x + out * right, y - out * up, 2, g.theme().channel(primary.channel()), to.offNose() > 90);
    }
}
