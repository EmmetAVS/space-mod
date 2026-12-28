package world01spike;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** A player without a window: answers what a client must answer, and remembers what it was sent. */
final class FakeClient {
    final ServerPlayer player;
    private final EmbeddedChannel channel;
    /** Packets of this tick that matter to a handover, in order. */
    final List<String> heard = new ArrayList<>();
    int chunks;

    FakeClient(MinecraftServer server, String name) {
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
        player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        player.setGameMode(GameType.CREATIVE);
    }

    /** Takes what was sent since the last call. */
    void listen() {
        heard.clear();
        channel.runPendingTasks();
        Object sent;
        while ((sent = channel.readOutbound()) != null) {
            take(sent);
        }
    }

    private void take(Object sent) {
        switch (sent) {
            case BundlePacket<?> bundle -> bundle.subPackets().forEach(this::take);
            case ClientboundRespawnPacket p -> heard.add("RESPAWN " + p.commonPlayerSpawnInfo().dimension().location());
            case ClientboundPlayerPositionPacket p -> {
                heard.add(String.format("position %.0f %.0f %.0f", p.getX(), p.getY(), p.getZ()));
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(p.getId()));
            }
            case ClientboundAddEntityPacket p -> heard.add("add " + p.getId() + (p.getId() == Spike.vehicleId() ? " (vehicle)" : ""));
            case ClientboundRemoveEntitiesPacket p -> heard.add("remove " + p.getEntityIds());
            case ClientboundSetPassengersPacket p -> heard.add("passengers of " + p.getVehicle() + ": " + p.getPassengers().length);
            case ClientboundLevelChunkWithLightPacket p -> {
                chunks++;
                if (heard.isEmpty() || !heard.getLast().startsWith("chunks")) {
                    heard.add("chunks 1");
                } else {
                    heard.add("chunks " + (Integer.parseInt(heard.removeLast().substring(7)) + 1));
                }
            }
            case ClientboundGameEventPacket p -> {
                if (p.getEvent() == ClientboundGameEventPacket.LEVEL_CHUNKS_LOAD_START) {
                    heard.add("load start");
                }
            }
            case ClientboundChunkBatchFinishedPacket p ->
                    player.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(64));
            case ClientboundKeepAlivePacket p ->
                    player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(p.getId()));
            case Packet<?> p -> { }
            default -> { }
        }
    }
}
