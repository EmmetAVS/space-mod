package spacemod.client;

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
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import spacemod.client.craft.PilotKeys;
import spacemod.craft.CraftEntity;
import spacemod.instruments.TargetReadout;
import spacemod.instruments.TargetText;
import spacemod.target.ComputerRequest;
import spacemod.target.ContactList;
import spacemod.target.TargetUpdate;

/**
 * The navigation computer (UI-05 R1): the contacts that the server sends, and the choice of a
 * target among them. The order of the rows changes only when the pilot asks.
 */
public final class NavigationComputerScreen extends Screen {
    private static final int ROW_HEIGHT = 14;
    private static final int TOP = 32;
    private static final int BOTTOM = 36;
    private static final int TEXT = 0xFFF4F8FB;
    private static final int LABEL = 0xFFB3C3D1;
    private static final int ACCENT = 0xFF83D8E7;
    private static final int CHOSEN = 0x8034707C;

    static {
        ContactList.onReceived = message -> {
            if (Minecraft.getInstance().screen instanceof NavigationComputerScreen screen) {
                screen.receive(message.contacts());
            }
        };
    }

    private final KeyMapping key;
    private final CraftEntity craft;
    private final List<UUID> order = new ArrayList<>();
    private final Map<UUID, TargetUpdate.Content> contacts = new HashMap<>();
    private Contacts list;
    private boolean received;
    private boolean opened;

    public NavigationComputerScreen(KeyMapping key, CraftEntity craft) {
        super(Component.literal("Navigation computer"));
        this.key = key;
        this.craft = craft;
    }

    @Override
    protected void init() {
        list = addRenderableWidget(new Contacts(width, height - TOP - BOTTOM));
        list.fill();
        int middle = width / 2;
        int y = height - 28;
        addRenderableWidget(Button.builder(Component.literal("Sort"), button -> {
            sort();
            list.fill();
        }).bounds(middle - 154, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Clear"),
                button -> send(ComputerRequest.Action.CLEAR, null)).bounds(middle - 50, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose())
                .bounds(middle + 54, y, 100, 20).build());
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
        boolean changed = order.removeIf(id -> !contacts.containsKey(id));
        for (TargetUpdate.Content contact : latest) {
            if (!order.contains(contact.id())) {
                order.add(contact.id());
                changed = true;
            }
        }
        if (!received) {
            received = true;
            sort();
            changed = true;
        }
        if (changed) {
            list.fill();
        }
    }

    private void sort() {
        order.sort(Comparator.comparingDouble(id -> contacts.get(id).separation().norm()));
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

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (key.matchesMouse(button)) {
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 12, ACCENT);
        if (order.isEmpty()) {
            graphics.drawCenteredString(font, received ? "No contacts" : "Waiting for contacts",
                    width / 2, TOP + 12, LABEL);
        }
    }

    private final class Contacts extends ObjectSelectionList<Row> {
        Contacts(int width, int height) {
            super(NavigationComputerScreen.this.minecraft, width, height, TOP, ROW_HEIGHT);
        }

        void fill() {
            double scroll = getScrollAmount();
            clearEntries();
            order.forEach(id -> addEntry(new Row(id)));
            setScrollAmount(scroll);
        }

        @Override
        public int getRowWidth() {
            return Math.min(width - 20, 340);
        }

        @Override
        protected int getScrollbarPosition() {
            return (width + getRowWidth()) / 2 + 4;
        }
    }

    private final class Row extends ObjectSelectionList.Entry<Row> {
        private final UUID id;

        Row(UUID id) {
            this.id = id;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int rowWidth, int rowHeight,
                int mouseX, int mouseY, boolean hovering, float partialTick) {
            TargetUpdate.Content contact = contacts.get(id);
            if (contact == null) {
                return;
            }
            boolean chosen = TargetHud.isTarget(id);
            if (chosen) {
                graphics.fill(left - 2, top - 2, left + rowWidth - 2, top + rowHeight + 1, CHOSEN);
            }
            TargetText text = TargetText.of(contact.name(),
                    TargetReadout.of(contact.separation(), contact.relativeVelocity()));
            int y = top + 1;
            graphics.drawString(font, (chosen ? "> " : "") + text.name(), left + 2, y, chosen ? ACCENT : TEXT);
            graphics.drawString(font, contact.player() ? "Player" : "Craft", left + rowWidth * 36 / 100, y, LABEL);
            int distanceRight = left + rowWidth * 66 / 100;
            graphics.drawString(font, text.distance(), distanceRight - font.width(text.distance()), y, TEXT);
            graphics.drawString(font, text.closing(), left + rowWidth - 8 - font.width(text.closing()), y, TEXT);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            send(ComputerRequest.Action.SELECT, id);
            return true;
        }

        @Override
        public Component getNarration() {
            TargetUpdate.Content contact = contacts.get(id);
            return Component.literal(contact == null ? "" : contact.name());
        }
    }
}
