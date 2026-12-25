package spacemod.gametest;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import spacemod.craft.CraftEntity;
import spacemod.region.RegionChunks;
import spacemod.space.SpaceDimension;

/**
 * As much of a client as the server notices: answers teleports and chunks, floats on at its velocity
 * unless told otherwise, and remembers which entities it was told to forget. It has not the mod's
 * channel, so the server sends it Minecraft's own packets for its velocity.
 */
final class TestClient {
    private static final Map<UUID, TestClient> CLIENTS = new HashMap<>();
    /** What tests look at after everything has moved and has its place in a tick. */
    private static final List<Runnable> WATCHES = new ArrayList<>();
    private static boolean listening;

    final ServerPlayer player;
    private final EmbeddedChannel channel;
    final Set<Integer> visible = new HashSet<>();
    final List<Integer> removed = new ArrayList<>();
    /** The circumstances of each, as found when the message was read. */
    final List<String> how = new ArrayList<>();
    /** Blocks per tick. */
    Vec3 velocity = Vec3.ZERO;
    Vec3 position;
    int teleports;
    int chunks;
    /** While true the client is silent, as one whose connection has stalled. */
    boolean silent;

    private TestClient(ServerPlayer player) {
        this.player = player;
        this.channel = TestSupport.CHANNELS.get(player.getUUID());
        this.position = player.position();
    }

    static TestClient of(ServerPlayer player) {
        listen();
        return CLIENTS.compute(player.getUUID(), (id, old) ->
                old != null && old.player == player ? old : new TestClient(player));
    }

    private static void listen() {
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, event -> {
                CLIENTS.values().removeIf(client -> client.player.hasDisconnected() || client.player.isRemoved()
                        || event.getServer().getPlayerList().getPlayer(client.player.getUUID()) != client.player);
                CLIENTS.values().forEach(TestClient::tick);
            });
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, event -> giveChunksTime(event.getServer()));
            // Registered after the mod's own listener of the same priority, and so called after it.
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ServerTickEvent.Post.class,
                    event -> List.copyOf(WATCHES).forEach(Runnable::run));
        }
    }

    /**
     * Ticks follow each other at once here, while chunks load in real time as ever. Ahead of a craft
     * that somebody flies they get up to the 50 ms that a tick lasts on any other server, or it would
     * outrun them.
     */
    private static void giveChunksTime(MinecraftServer server) {
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        for (ServerPlayer rider : space.players()) {
            if (!(rider.getVehicle() instanceof CraftEntity craft)) {
                continue;
            }
            Vec3 ahead = craft.position().add(craft.position().subtract(craft.xo, craft.yo, craft.zo).scale(20));
            if (!RegionChunks.runsEntities(space, BlockPos.containing(ahead))) {
                runChunkTasks(space, 50, () -> RegionChunks.runsEntities(space, BlockPos.containing(ahead)));
                return;
            }
        }
    }

    /** What a server does in the rest of a tick's 50 ms, for so many or until there is no need. */
    static void runChunkTasks(ServerLevel level, int millis, BooleanSupplier enough) {
        long end = System.nanoTime() + millis * 1_000_000L;
        while (System.nanoTime() < end && !enough.getAsBoolean()) {
            if (!level.getChunkSource().pollTask()) {
                Thread.onSpinWait();
            }
        }
    }

    /**
     * Waits out the 50 ms a real server's tick takes, running queued tasks and loading chunks as a
     * server does that is idle. By itself Minecraft does not load any here once the test server is
     * behind its clock, which it is after a few slow ticks.
     */
    static void awaitRealTick(GameTestHelper helper) {
        MinecraftServer server = TestSupport.server(helper);
        long end = System.nanoTime() + 50_000_000;
        server.managedBlock(() -> {
            for (ServerLevel level : server.getAllLevels()) {
                while (System.nanoTime() < end && level.getChunkSource().pollTask()) { }
            }
            return System.nanoTime() >= end;
        });
    }

    static void watch(Runnable watch) {
        listen();
        WATCHES.add(watch);
    }

    static void unwatch(Runnable watch) {
        WATCHES.remove(watch);
    }

    void forgetRemoved() {
        removed.clear();
        how.clear();
    }

    /** Reads what has been sent, which also happens every tick. */
    void read() {
        channel.runPendingTasks();
        for (Object message; (message = channel.readOutbound()) != null;) {
            read(message);
        }
    }

    private void read(Object message) {
        switch (message) {
            case ClientboundBundlePacket bundle -> bundle.subPackets().forEach(this::read);
            case ClientboundAddEntityPacket add -> visible.add(add.getId());
            case ClientboundRemoveEntitiesPacket remove -> remove.getEntityIds().forEach(id -> {
                visible.remove((int) id);
                removed.add(id);
                Entity gone = player.serverLevel().getEntity(id);
                how.add("tick " + player.server.getTickCount() + ": " + (gone == null ? id + ", which is not there" : gone.getType()
                        .toShortString() + " " + id + " in chunk " + gone.chunkPosition() + (player.connection.chunkSender
                        .isPending(gone.chunkPosition().toLong()) ? ", which is not sent," : "") + " "
                        + gone.distanceTo(player) + " blocks away in chunk " + player.chunkPosition()));
            });
            case ClientboundLevelChunkWithLightPacket chunk -> chunks++;
            case ClientboundSetEntityMotionPacket motion -> {
                if (motion.getId() == player.getId()) {
                    velocity = new Vec3(motion.getXa(), motion.getYa(), motion.getZa());
                }
            }
            case ClientboundPlayerPositionPacket to -> {
                var relative = to.getRelativeArguments();
                position = new Vec3(
                        to.getX() + (relative.contains(RelativeMovement.X) ? position.x : 0),
                        to.getY() + (relative.contains(RelativeMovement.Y) ? position.y : 0),
                        to.getZ() + (relative.contains(RelativeMovement.Z) ? position.z : 0));
                velocity = new Vec3(relative.contains(RelativeMovement.X) ? velocity.x : 0,
                        relative.contains(RelativeMovement.Y) ? velocity.y : 0,
                        relative.contains(RelativeMovement.Z) ? velocity.z : 0);
                teleports++;
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(to.getId()));
                send();
            }
            default -> { }
        }
    }

    private void tick() {
        if (silent) {
            return;
        }
        player.connection.chunkSender.onChunkBatchReceivedByClient(64);
        read();
        if (player.isPassenger()) {
            position = player.position();
            velocity = Vec3.ZERO;
            // As a rider's client does every tick. Minecraft then looks again at what they see.
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), false));
        } else if (player.isAlive() && (velocity.lengthSqr() > 4e-8 || player.tickCount % 20 == 0)) {
            position = position.add(velocity);
            send();
        }
    }

    private void send() {
        if (!player.isPassenger()) {
            player.connection.handleMovePlayer(
                    new ServerboundMovePlayerPacket.Pos(position.x, position.y, position.z, false));
        }
    }
}
