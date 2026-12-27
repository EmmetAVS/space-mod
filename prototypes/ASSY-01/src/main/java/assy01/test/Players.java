package assy01.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/** A player without a game window: the server treats it as any other. */
public final class Players {
    /** What the server has sent each of them, for a test that plays their client. */
    private static final Map<ServerPlayer, EmbeddedChannel> CHANNELS = new WeakHashMap<>();

    static EmbeddedChannel channel(ServerPlayer player) {
        return CHANNELS.get(player);
    }

    public static ServerPlayer join(ServerLevel level, BlockPos at, String name) {
        ServerPlayer player = place(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        return player;
    }

    private static ServerPlayer place(ServerLevel level, GameProfile profile) {
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        // Every mod's messages may go to it; some send theirs to each player without asking.
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player,
                CommonListenerCookie.createInitial(profile, false));
        CHANNELS.put(player, channel);
        return player;
    }

    /** Joins one who has been here before: the game puts them where they left. */
    public static ServerPlayer rejoin(ServerLevel level, String name) {
        return place(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
    }

    public static void leave(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
    }

    private Players() {}
}
