package spacemod.client.craft;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.craft.CraftEntity;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.space.SpaceDimension;

/**
 * Development tool for REND-07's visual check, run by {@code ./gradlew :mod:runEffectCapture} and
 * inert otherwise. It makes a new world, spawns a craft, photographs it from fixed viewpoints in
 * fixed flight states and quits. The states are substituted on the client, so the pictures show the
 * renderer in the real game but say nothing about synchronization or control.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
final class EffectCapture {
    private static final boolean ENABLED = Boolean.getBoolean("spacemod.capture");
    private static final Logger LOG = LogUtils.getLogger();
    private static final Vec SPAWN = new Vec(0.5, 100, 0.5);
    private static final int SETTLE_TICKS = 30;

    /**
     * @param azimuth degrees round the craft: 0 is behind, 90 its left
     * @param aft how far behind the craft's centre the camera looks
     * @param throttle null when the engine is not firing
     * @param seat the seat to view from instead, or -1
     */
    private record Shot(String name, double azimuth, double elevation, double distance, double aft,
                        Double throttle, Vec steering, int seat) {}

    private static final List<Shot> SHOTS = shots();

    private static boolean creating;
    private static UUID craftId;
    private static int next = -1;
    private static int wait = 100;

    private static List<Shot> shots() {
        List<Shot> shots = new ArrayList<>();
        shots.add(new Shot("01_off", 75, 12, 24, 9, null, Vec.ZERO, -1));
        for (int percent : new int[] {25, 50, 100}) {
            shots.add(new Shot("02_throttle_" + percent, 75, 12, 24, 9, percent / 100.0, Vec.ZERO, -1));
        }
        shots.add(new Shot("03_rear_quarter", 35, 22, 24, 9, 1.0, Vec.ZERO, -1));
        shots.add(new Shot("03_behind", 0, 0, 22, 0, 1.0, Vec.ZERO, -1));
        shots.add(new Shot("03_above", 90, 85, 26, 9, 1.0, Vec.ZERO, -1));
        shots.add(new Shot("03_front_quarter", 145, 18, 26, 9, 1.0, Vec.ZERO, -1));
        shots.add(new Shot("04_distance_12", 70, 10, 12, 9, 1.0, Vec.ZERO, -1));
        shots.add(new Shot("04_distance_80", 70, 10, 80, 9, 1.0, Vec.ZERO, -1));
        shots.add(new Shot("05_pitch_up", 90, 8, 17, 0, null, new Vec(-1, 0, 0), -1));
        shots.add(new Shot("05_yaw_left", 90, 70, 17, 0, null, new Vec(0, 1, 0), -1));
        shots.add(new Shot("05_roll", 145, 5, 22, 0, null, new Vec(0, 0, 1), -1));
        shots.add(new Shot("06_burn_and_turn", 40, 30, 24, 4, 1.0, new Vec(1, 1, 1), -1));
        shots.add(new Shot("07_passenger", 0, 0, 0, 0, 1.0, new Vec(1, 1, 1), 1));
        return shots;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!creating) {
            if (minecraft.screen instanceof TitleScreen && minecraft.getOverlay() == null) {
                creating = true;
                createWorld(minecraft);
            }
            return;
        }
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.level == null || minecraft.player == null || --wait > 0) {
            return;
        }
        UUID playerId = minecraft.player.getUUID();
        if (craftId == null) {
            minecraft.options.pauseOnLostFocus = false;
            minecraft.options.hideGui = true;
            minecraft.options.fov().set(70);
            craftId = UUID.randomUUID(); // placeholder until the server has spawned the craft
            server.execute(() -> spawn(server, playerId));
            wait = 100;
            return;
        }
        if (next >= 0) {
            Screenshot.grab(minecraft.gameDirectory, SHOTS.get(next).name() + ".png",
                    minecraft.getMainRenderTarget(), message -> LOG.info(message.getString()));
        }
        if (++next >= SHOTS.size()) {
            minecraft.stop();
            return;
        }
        Shot shot = SHOTS.get(next);
        show(shot);
        server.execute(() -> view(server, playerId, shot));
        wait = SETTLE_TICKS;
    }

    private static void createWorld(Minecraft minecraft) {
        LevelSettings settings = new LevelSettings("effect-capture", GameType.CREATIVE, false,
                Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        minecraft.createWorldOpenFlows().createFreshLevel("effect-capture", settings,
                new WorldOptions(1, false, false), WorldPresets::createNormalWorldDimensions, minecraft.screen);
    }

    private static void spawn(IntegratedServer server, UUID playerId) {
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(space, SPAWN.x(), SPAWN.y(), SPAWN.z() - 24, 0, 0);
        CraftEntity craft = CraftEntity.create(space, new CraftPose(SPAWN, Quat.IDENTITY));
        space.addFreshEntity(craft);
        craftId = craft.getUUID();
    }

    private static void show(Shot shot) {
        boolean firing = shot.throttle() != null;
        FlightTelemetry state = new FlightTelemetry(100, false, firing ? shot.throttle() : 0, firing, firing,
                shot.steering());
        CraftDrawing.readings = craft -> Optional.of(state);
    }

    private static void view(IntegratedServer server, UUID playerId, Shot shot) {
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (!(space.getEntity(craftId) instanceof CraftEntity craft)) {
            LOG.error("The capture craft is missing");
            return;
        }
        if (shot.seat() >= 0) {
            player.setGameMode(GameType.CREATIVE);
            String refusal = craft.board(player, shot.seat());
            if (refusal != null) {
                LOG.error("Cannot board: {}", refusal);
                return;
            }
            // Seated look is relative to the craft: out of the side window, towards the tail.
            player.connection.teleport(player.getX(), player.getY(), player.getZ(), 115, 0);
            return;
        }
        double a = Math.toRadians(shot.azimuth());
        double e = Math.toRadians(shot.elevation());
        Vec offset = new Vec(Math.sin(a) * Math.cos(e), Math.sin(e), -Math.cos(a) * Math.cos(e))
                .scale(shot.distance());
        CraftPose pose = craft.pose();
        Vec target = pose.position().add(pose.rotation().apply(new Vec(0, 0, -shot.aft())));
        Vec eye = target.add(pose.rotation().apply(offset));
        Vec look = target.sub(eye).scale(1 / shot.distance());
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x(), look.z()));
        float pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, look.y()))));
        player.teleportTo(space, eye.x(), eye.y() - player.getEyeHeight(), eye.z(), yaw, pitch);
    }
}
