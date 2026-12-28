package world01;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import spacemod.SpaceMod;
import spacemod.clock.ClockSync;
import spacemod.craft.CraftEntities;
import world01.net.Messages;

/**
 * A player without a window, on a real server: it joins through the player list, answers what a client must
 * answer, and keeps what a client would know: which entities there are and who rides what.
 */
public final class FakeClient {
    /** An entity the client has been told of. */
    public record Known(int id, EntityType<?> type, UUID uuid) {}

    /** One thing the client was sent; {@code bundle} counts bundles, 0 for none. */
    public record Heard(String what, int bundle, Packet<?> packet) {}

    /** Minecraft's default asks for 2 chunks around the player; this gets as many as the server gives. */
    private static final ClientInformation FAR = new ClientInformation("en_us", 32, ChatVisiblity.FULL, true, 0,
            HumanoidArm.RIGHT, false, false);
    private static final List<FakeClient> ALL = new ArrayList<>();

    public final ServerPlayer player;
    private final EmbeddedChannel channel;
    private final Map<Integer, Known> known = new HashMap<>();
    private final Map<Integer, Integer> vehicle = new HashMap<>();
    /** The chunks the client has, as {@code ChunkPos.toLong}. */
    public final LongSet chunks = new LongOpenHashSet();
    /** What came in the last {@link #listen}. */
    public final List<Heard> heard = new ArrayList<>();
    private int bundles;
    private int bundle;
    /** Whether the client is busy: it is sent things but answers nothing. */
    public boolean silent;

    /** The same name gives the same player on every start of a server, as offline mode does. */
    public static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    public FakeClient(MinecraftServer server, String name) {
        GameProfile profile = new GameProfile(id(name), name);
        player = new ServerPlayer(server, server.overworld(), profile, FAR);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, FAR, false));
        player.setGameMode(GameType.CREATIVE);
        // The server ticks it, and notices when it is gone, as with any other.
        server.getConnection().getConnections().add(connection);
        ALL.add(this);
    }

    /**
     * Logs out everyone the server stops with. Its own loop over the players skips every second one of these,
     * because their connections close at once and not a moment later, and then never finishes saving.
     */
    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Stopping {
        @SubscribeEvent
        static void stopping(ServerStoppingEvent event) {
            for (FakeClient client : ALL) {
                if (event.getServer().getPlayerList().getPlayers().contains(client.player)) {
                    client.player.connection.onDisconnect(
                            new DisconnectionDetails(Component.literal("Server closed")));
                }
            }
            ALL.clear();
        }

        private Stopping() {}
    }

    /** As when a client's process ends: the server notices in its next look at its connections. */
    public void disconnect() {
        channel.close();
    }

    /** Takes what was sent since the last call and answers it. */
    public void listen() {
        heard.clear();
        channel.runPendingTasks();
        Object sent;
        while ((sent = channel.readOutbound()) != null) {
            take(sent);
        }
    }

    public Collection<Known> known() {
        return known.values();
    }

    /** The vehicle this client believes its own player is in, or null. */
    public Known riding() {
        Integer id = vehicle.get(player.getId());
        return id == null ? null : known.get(id);
    }

    /** Whether the client has the entity {@code uuid}. */
    public boolean sees(UUID uuid) {
        return known.values().stream().anyMatch(k -> k.uuid.equals(uuid));
    }

    public long craftSeen() {
        return known.values().stream().filter(k -> k.type == CraftEntities.CRAFT.get()).count();
    }

    private void add(String what, Packet<?> packet) {
        heard.add(new Heard(what, bundle, packet));
    }

    private void take(Object sent) {
        switch (sent) {
            case BundlePacket<?> all -> {
                bundle = ++bundles;
                all.subPackets().forEach(this::take);
                bundle = 0;
            }
            case ClientboundRespawnPacket p -> {
                known.clear();
                vehicle.clear();
                chunks.clear();
                add("respawn " + p.commonPlayerSpawnInfo().dimension().location(), p);
            }
            case ClientboundPlayerPositionPacket p -> {
                add("position", p);
                if (!silent) {
                    player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(p.getId()));
                }
            }
            case ClientboundAddEntityPacket p -> {
                known.put(p.getId(), new Known(p.getId(), p.getType(), p.getUUID()));
                add((p.getType() == CraftEntities.CRAFT.get() ? "craft " : "entity ") + p.getId(), p);
            }
            case ClientboundRemoveEntitiesPacket p -> {
                p.getEntityIds().forEach(id -> {
                    known.remove(id);
                    vehicle.remove(id);
                    vehicle.values().removeIf(v -> v == id);
                });
                add("remove " + p.getEntityIds(), p);
            }
            case ClientboundSetPassengersPacket p -> {
                vehicle.values().removeIf(v -> v == p.getVehicle());
                for (int passenger : p.getPassengers()) {
                    // As a client: a message about an entity it does not have is dropped.
                    if (known.containsKey(p.getVehicle())
                            && (passenger == player.getId() || known.containsKey(passenger))) {
                        vehicle.put(passenger, p.getVehicle());
                    }
                }
                add("passengers " + p.getVehicle(), p);
            }
            case ClientboundLevelChunkWithLightPacket p -> {
                chunks.add(ChunkPos.asLong(p.getX(), p.getZ()));
                add("chunk " + p.getX() + " " + p.getZ(), p);
            }
            case ClientboundForgetLevelChunkPacket p -> chunks.remove(p.pos().toLong());
            case ClientboundCustomPayloadPacket p -> {
                if (p.payload() instanceof Messages.Crossing m) {
                    add("crossing " + m.phase(), p);
                } else {
                    add(p.payload() instanceof ClockSync ? "clock" : "payload", p);
                }
            }
            case ClientboundChunkBatchFinishedPacket p -> {
                if (!silent) {
                    player.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(64));
                }
            }
            case ClientboundKeepAlivePacket p ->
                    player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(p.getId()));
            case Packet<?> p -> add("other", p);
            default -> { }
        }
    }
}
