package region02.restart;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

/** Players with no client: they join through the player list, so that every login event fires. */
public final class FakePlayers {
    public record Joined(ServerPlayer player, EmbeddedChannel channel) {}

    /** The same name gives the same player on every start of a server. */
    public static GameProfile profile(String name) {
        return new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
    }

    public static Joined join(MinecraftServer server, GameProfile profile) {
        ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        player.setGameMode(GameType.CREATIVE);
        player.hasChangedDimension();
        return new Joined(player, channel);
    }

    /** What a client would do each tick: acknowledge chunks, and drain what was sent. */
    public static void answer(Joined joined) {
        joined.player().connection.chunkSender.onChunkBatchReceivedByClient(64);
        joined.channel().runPendingTasks();
        while (joined.channel().readOutbound() != null) {
            // Nothing reads it.
        }
    }

    private FakePlayers() {}
}
