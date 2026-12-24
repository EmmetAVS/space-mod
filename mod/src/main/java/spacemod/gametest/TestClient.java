package spacemod.gametest;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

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
            // Registered after the mod's own listener of the same priority, and so called after it.
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ServerTickEvent.Post.class,
                    event -> List.copyOf(WATCHES).forEach(Runnable::run));
        }
    }

    static void watch(Runnable watch) {
        listen();
        WATCHES.add(watch);
    }

    static void unwatch(Runnable watch) {
        WATCHES.remove(watch);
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
        } else if (velocity.lengthSqr() > 4e-8 && player.isAlive()) {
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
