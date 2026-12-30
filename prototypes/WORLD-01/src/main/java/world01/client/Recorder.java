package world01.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import spacemod.SpaceMod;
import spacemod.client.SkyState;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;
import world01.Way;
import world01.net.Messages.Crossing;
import world01.server.Csv;

/** What each frame showed and how long the parts of a change of world took, for tools/analyze.py. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class Recorder {
    private static final Csv CSV = Csv.ofProperty();
    private static final Map<String, long[]> SUMS = new HashMap<>();
    private static long frame;
    private static int ticks;

    static void frame(Way way, float opacity, boolean between, boolean gaveUp) {
        if (CSV == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return;
        }
        frame++;
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        CraftEntity own = player.getVehicle() instanceof CraftEntity c ? c : null;
        StringJoiner craft = new StringJoiner(" ");
        int players = 0;
        StringJoiner others = new StringJoiner(" ");
        float partial = minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof CraftEntity c) {
                var at = c.pose(partial).position();
                craft.add(c.craftId() + ":" + round(at.x() - camera.x) + ":" + round(at.y() - camera.y) + ":"
                        + round(at.z() - camera.z));
            } else if (entity instanceof Player other && entity != player) {
                players++;
                others.add(other(other, partial));
            }
        }
        Riders.nextFrame();
        var target = minecraft.getMainRenderTarget();
        // "between": the frame Minecraft draws in the middle of changing worlds, without either of them.
        CSV.row("client-frames", "nanos,frame,step,running,dimension,screen,way,opacity,between,gave_up,own,seat,sky,"
                        + "craft,players,keys_game,keys_hand,yaw,pitch,cam_x,cam_y,cam_z,ticks,width,height,chunks,others",
                System.nanoTime(), frame, SessionHud.stepNumber(), SessionHud.running() ? 1 : 0,
                level.dimension().location(), minecraft.screen == null ? "" : minecraft.screen.getClass().getSimpleName(),
                way, opacity, between ? 1 : 0, gaveUp ? 1 : 0, own == null ? "" : own.craftId(),
                own == null ? -1 : own.seatOf(player),
                level.dimension() == SpaceDimension.KEY ? SkyState.drawn().source() : "", craft, players,
                keys(minecraft, true), keys(minecraft, false), player.getYRot(), player.getXRot(), camera.x, camera.y,
                camera.z, ticks, target.width, target.height, level.getChunkSource().getLoadedChunksCount(),
                others);
    }

    /** Another player: whether this frame drew them, the craft they ride, and how far from its seat they are. */
    private static String other(Player other, float partial) {
        String ride = "-:0";
        if (other.getVehicle() instanceof CraftEntity c && c.seatOf(other) >= 0) {
            var eye = c.pose(partial).toWorld(CraftDesign.eye(c.seatOf(other)));
            ride = c.craftId() + ":" + round(other.getEyePosition(partial).distanceTo(
                    new Vec3(eye.x(), eye.y(), eye.z())));
        }
        return other.getUUID() + ":" + (Riders.wasDrawn(other) ? 1 : 0) + ":" + ride;
    }

    private static double round(double value) {
        return Math.rint(value * 1e4) / 1e4;
    }

    /** The movement keys that are down, by the game's account or by the keyboard's. */
    private static String keys(Minecraft minecraft, boolean game) {
        Options o = minecraft.options;
        StringBuilder out = new StringBuilder();
        KeyMapping[] all = {o.keyUp, o.keyLeft, o.keyDown, o.keyRight, o.keyJump};
        for (int i = 0; i < all.length; i++) {
            boolean down = game ? all[i].isDown() : all[i].getKey().getType() == InputConstants.Type.KEYSYM
                    && InputConstants.isKeyDown(minecraft.getWindow().getWindow(), all[i].getKey().getValue());
            if (down) {
                out.append("FLBRJ".charAt(i));
            }
        }
        return out.toString();
    }

    static void mark(String phase, Crossing message) {
        if (CSV != null) {
            CSV.row("client-crossings", "nanos,phase,number,way,to_space,craft,lean,step", System.nanoTime(), phase,
                    message.number(), Way.values()[message.way()], message.toSpace() ? 1 : 0, message.craft(),
                    message.lean() ? 1 : 0, SessionHud.stepNumber());
        }
    }

    public static void time(String what, Runnable work) {
        long from = System.nanoTime();
        work.run();
        if (CSV != null) {
            CSV.row("client-times", "nanos,what,ms", from, what, (System.nanoTime() - from) / 1e6);
        }
    }

    /** Only if it took long: for what is done in every frame. */
    public static void timeLong(String what, Runnable work) {
        long from = System.nanoTime();
        work.run();
        double ms = (System.nanoTime() - from) / 1e6;
        if (CSV != null && ms >= 5) {
            CSV.row("client-times", "nanos,what,ms", from, what, ms);
        }
    }

    public static void sum(String what, Runnable work) {
        long from = System.nanoTime();
        work.run();
        SUMS.computeIfAbsent(what, k -> new long[1])[0] += System.nanoTime() - from;
    }

    public static void sums() {
        if (SUMS.isEmpty()) {
            return;
        }
        SUMS.forEach((what, nanos) -> {
            if (CSV != null) {
                CSV.row("client-times", "nanos,what,ms", System.nanoTime(), what, nanos[0] / 1e6);
            }
        });
        SUMS.clear();
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (++ticks % 40 == 0 && CSV != null) {
            CSV.flush();
        }
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (CSV != null) {
            CSV.flush();
        }
    }

    private Recorder() {}
}
