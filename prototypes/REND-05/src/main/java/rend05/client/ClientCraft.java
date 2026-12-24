package rend05.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rend05.net.Messages;
import rend05.view.Chooser;
import rend05.view.ClientTable;
import rend05.view.Coast;
import rend05.view.CraftHistory;
import rend05.view.FrameGate;
import rend05.view.FramePlan;
import rend05.view.Placement;
import rend05.view.ViewFrame;
import spacemod.SpaceMod;
import spacemod.clock.ClockSync;
import spacemod.coast.Bodies;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Vec;
import spacemod.sky.DisplayClock;
import spacemod.space.SpaceDimension;

/** What this client has been told of the craft, and what each frame draws of them. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class ClientCraft {
    /**
     * One picture's craft.
     *
     * @param view the viewer's place, or null if not known
     * @param own the viewer's craft, or null
     * @param inView filled while drawing: the craft the view can contain
     */
    public record Picture(long displayTime, ViewFrame view, UUID own, Map<UUID, CraftEntity> entities,
            List<FramePlan.Drawn> drawn, Set<UUID> inView) {}

    private static final Messages.Control PRODUCT =
            new Messages.Control(Chooser.Policy.SWITCH.ordinal(), false, false, false, Optional.empty());

    private static final ClientTable TABLE = new ClientTable();
    private static final FrameGate GATE = new FrameGate();
    private static final DisplayClock CLOCK = new DisplayClock();
    private static Messages.Control control = PRODUCT;
    private static FrameGate.Frame frame;
    private static Picture picture;

    public static void states(Messages.States message) {
        TABLE.apply(message.update());
    }

    public static void frame(Messages.Frame message) {
        GATE.receive(message.frame());
    }

    public static void control(Messages.Control message) {
        control = message;
    }

    public static Messages.Control control() {
        return control;
    }

    public static Chooser.Policy policy() {
        return Chooser.Policy.values()[control.policy()];
    }

    /** The picture last planned, or null. */
    public static Picture picture() {
        return picture;
    }

    /** The number of the floating viewer's frame in use, or 0. */
    static int frameSequence() {
        return frame == null ? 0 : frame.sequence();
    }

    private static Vec vec(Vec3 v) {
        return new Vec(v.x, v.y, v.z);
    }

    /**
     * Where the viewer stands at {@code t}. Seated: their own craft as the product draws it, with its state.
     * Floating: their region's frame.
     */
    private static Optional<ViewFrame> view(LocalPlayer player, long t, float partialTick) {
        if (player.getVehicle() instanceof CraftEntity own) {
            CraftHistory history = TABLE.histories().get(own.craftId());
            if (history == null) {
                return Optional.empty();
            }
            return history.at(t).map(s -> new ViewFrame(own.pose(partialTick).position(), s.state()));
        }
        frame = GATE.at(vec(player.position()));
        if (frame == null || frame.anchor() == null) {
            return Optional.empty();
        }
        Vec anchor = frame.anchor();
        return Coast.at(frame.origin(), t).map(state -> new ViewFrame(anchor, state));
    }

    /** Chooses and places everything of one picture. Called once a frame, before the craft are drawn. */
    public static Picture plan(float partialTick, Vec camera, double farPlane, double pixelsPerRadian) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Map<UUID, CraftEntity> entities = new LinkedHashMap<>();
        Map<UUID, CraftPose> poses = new LinkedHashMap<>();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof CraftEntity craft && !craft.isRemoved()) {
                entities.put(craft.craftId(), craft);
                poses.put(craft.craftId(), craft.pose(partialTick));
            }
        }
        long t = CLOCK.isRunning() ? CLOCK.at(partialTick) : 0;
        ViewFrame view = CLOCK.isRunning() ? view(player, t, partialTick).orElse(null) : null;
        UUID own = player.getVehicle() instanceof CraftEntity craft ? craft.craftId() : null;
        // Without a place to stand, only the product's drawing is possible.
        List<Chooser.Item> items = new ArrayList<>(Chooser.choose(policy(), entities.keySet(),
                view == null ? Map.of() : TABLE.histories(), t));
        if (own != null) {
            // The viewer's own craft is the product's to draw, under either policy.
            items.removeIf(item -> item.id().equals(own));
            items.add(0, new Chooser.Item(own, Chooser.Source.ENTITY, null));
        }
        picture = new Picture(t, view, own, entities, FramePlan.plan(items, poses, view, camera, farPlane,
                pixelsPerRadian, Bodies.CATALOG), new HashSet<>());
        return picture;
    }

    /**
     * Under the single policy an entity is also put where its craft is drawn, with its riders, so that what
     * belongs to it goes with the drawing.
     */
    private static void placeEntities(LocalPlayer player, ClientLevel level) {
        long t = CLOCK.at(1);
        ViewFrame view = view(player, t, 1).orElse(null);
        if (view == null) {
            return;
        }
        List<CraftEntity> others = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof CraftEntity craft && craft != player.getVehicle()) {
                others.add(craft);
            }
        }
        for (CraftEntity craft : others) {
            CraftHistory history = TABLE.histories().get(craft.craftId());
            if (history == null) {
                continue;
            }
            history.at(t).filter(s -> s.state().body().equals(view.state().body())).ifPresent(shown -> {
                Vec at = Placement.nativePosition(view, shown.state());
                craft.clientPlace(new Vec3(at.x(), at.y(), at.z()), shown.rotation());
                craft.getPassengers().forEach(craft::positionRider);
            });
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null || level.dimension() != SpaceDimension.KEY) {
            reset();
            return;
        }
        ClockSync received = ClockSync.received();
        if (received == null) {
            return;
        }
        CLOCK.tick(received.micros());
        TABLE.prune(CLOCK.at(0));
        if (policy() == Chooser.Policy.SINGLE) {
            placeEntities(player, level);
        }
    }

    private static void reset() {
        TABLE.clear();
        GATE.clear();
        CLOCK.reset();
        frame = null;
        picture = null;
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        control = PRODUCT;
    }

    private ClientCraft() {}
}
