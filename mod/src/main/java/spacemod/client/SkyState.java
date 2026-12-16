package spacemod.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import spacemod.SpaceMod;
import spacemod.clock.ClockSync;
import spacemod.coast.Bodies;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.sky.CraftAssociation;
import spacemod.sky.CraftAssociation.Seen;
import spacemod.sky.CraftSky;
import spacemod.sky.DisplayClock;
import spacemod.sky.SkyScene;
import spacemod.space.SpaceDimension;

/**
 * Where the sky is drawn from on this client (FLY-01 R5 and R6): a viewer position chosen with
 * {@code /spacemodsky}, else the player's associated craft if it is orbiting, else REND-04's default
 * scene. Display only; nothing here is saved or sent.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SkyState {
    /** A scene and the name {@code /spacemodsky report} gives its source. */
    public record Drawn(String source, SkyScene scene) {}

    private static final Drawn DEFAULT = new Drawn("default", SkyScene.defaultScene());
    private static final CraftAssociation ASSOCIATION = new CraftAssociation();
    private static final DisplayClock CLOCK = new DisplayClock();

    private static Drawn manual;
    /** The orbiting craft the sky is drawn from, chosen each tick; null for none. */
    private static CraftEntity craft;

    /** Draws from {@code scene} until told otherwise; null returns to automatic selection. */
    public static void setManual(SkyScene scene) {
        manual = scene == null ? null : new Drawn("manual", scene);
    }

    /** What the sky shows in the frame being drawn now. Render thread only. */
    public static Drawn drawn() {
        if (manual != null) {
            return manual;
        }
        if (craft == null || craft.isRemoved() || !CLOCK.isRunning()) {
            return DEFAULT;
        }
        // Not the partial tick given to renderers, which stands at 1 while the game is frozen.
        long t = CLOCK.at(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
        AstroState state = craft.astroState(t).orElse(null);
        if (state == null) {
            return DEFAULT;
        }
        try {
            return new Drawn("craft " + craft.shortId(), CraftSky.scene(Bodies.CATALOG, state));
        } catch (IllegalStateException bodyCannotBePlaced) {
            return DEFAULT;
        }
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null || level.dimension() != SpaceDimension.KEY) {
            leaveSpace();
            return;
        }
        List<CraftEntity> loaded = new ArrayList<>();
        List<Seen> seen = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof CraftEntity c && !c.isRemoved()) {
                loaded.add(c);
                seen.add(new Seen(c.craftId(), c.position().distanceTo(player.position()),
                        c.orbit().isPresent()));
            }
        }
        ASSOCIATION.update(player.getVehicle() instanceof CraftEntity c ? c.craftId() : null, seen);
        UUID source = ASSOCIATION.source(seen);
        craft = null;
        for (CraftEntity c : loaded) {
            if (c.craftId().equals(source)) {
                craft = c;
            }
        }
        ClockSync received = ClockSync.received();
        if (received != null) {
            CLOCK.tick(received.micros());
            if (craft != null) {
                // Keeps frames from repeating whole hops of an old anchor. Display copy only.
                long t = CLOCK.at(0);
                craft.orbit().ifPresent(orbit -> orbit.advanceTo(t));
            }
            // Sample the same display clock after ticking it, regardless of the sky's craft association.
            NavigationHud.update(player.getVehicle(), CLOCK.at(1.0f));
        }
    }

    private static void leaveSpace() {
        ASSOCIATION.reset();
        CLOCK.reset();
        ClockSync.forget();
        craft = null;
        NavigationHud.clear();
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        leaveSpace();
        manual = null;
    }

    private SkyState() {}
}
