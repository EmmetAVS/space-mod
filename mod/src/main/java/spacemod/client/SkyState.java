package spacemod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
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
import spacemod.sky.CraftSky;
import spacemod.sky.DisplayClock;
import spacemod.sky.SkyScene;
import spacemod.space.SpaceDimension;

/**
 * Where the sky is drawn from on this client (FLY-01 R5 and R6, REGION-04 R5): a viewer position
 * chosen with {@code /spacemodsky}, else the orbiting craft the player sits in, else where they
 * float, else REND-04's default scene. Display only; nothing here is saved or sent.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class SkyState {
    /** A scene and the name {@code /spacemodsky report} gives its source. */
    public record Drawn(String source, SkyScene scene) {}

    private static final Drawn DEFAULT = new Drawn("default", SkyScene.defaultScene());
    private static final DisplayClock CLOCK = new DisplayClock();

    private static Drawn manual;

    /** Draws from {@code scene} until told otherwise; null returns to automatic selection. */
    public static void setManual(SkyScene scene) {
        manual = scene == null ? null : new Drawn("manual", scene);
    }

    /** What the sky shows in the frame being drawn now. Render thread only. */
    public static Drawn drawn() {
        if (manual != null) {
            return manual;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !CLOCK.isRunning()) {
            return DEFAULT;
        }
        // Not the partial tick given to renderers, which stands at 1 while the game is frozen.
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        long t = CLOCK.at(partial);
        String source;
        AstroState state;
        if (player.getVehicle() instanceof CraftEntity craft) {
            source = "craft " + craft.shortId();
            state = craft.astroState(t).orElse(null);
        } else {
            source = "floating";
            state = ClientRegion.state(player.getPosition(partial), t);
        }
        if (state == null) {
            return DEFAULT;
        }
        try {
            return new Drawn(source, CraftSky.scene(Bodies.CATALOG, state));
        } catch (IllegalStateException bodyCannotBePlaced) {
            return DEFAULT;
        }
    }

    /** Whether the universe time is known here. */
    static boolean hasTime() {
        return CLOCK.isRunning();
    }

    /** The universe time at the end of this client tick. */
    static long nextTime() {
        return CLOCK.at(1.0f);
    }

    // Before the player moves, who keeps pace with what is drawn at the end of the tick.
    @SubscribeEvent
    static void onTick(ClientTickEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null || level.dimension() != SpaceDimension.KEY) {
            leaveSpace();
            return;
        }
        ClockSync received = ClockSync.received();
        if (received != null) {
            CLOCK.tick(received.micros());
            long t = CLOCK.at(0);
            ClientRegion.advanceTo(t);
            if (player.getVehicle() instanceof CraftEntity craft) {
                // Keeps frames from repeating whole hops of an old anchor. Display copy only.
                craft.orbit().ifPresent(orbit -> orbit.advanceTo(t));
            }
        }
    }

    @SubscribeEvent
    static void onTicked(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && CLOCK.isRunning()) {
            NavigationHud.update(player.getVehicle(), nextTime());
        }
    }

    private static void leaveSpace() {
        ClientRegion.reset();
        CLOCK.reset();
        ClockSync.forget();
        NavigationHud.clear();
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        leaveSpace();
        manual = null;
    }

    private SkyState() {}
}
