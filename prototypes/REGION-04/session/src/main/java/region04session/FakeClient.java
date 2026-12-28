package region04session;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;

/** As much of a client as the server notices, for the rehearsal without windows. */
final class FakeClient {
    final ServerPlayer player;
    private final EmbeddedChannel channel;
    private Vec3 position;
    private Vec3 velocity = Vec3.ZERO;

    private FakeClient(ServerPlayer player, EmbeddedChannel channel) {
        this.player = player;
        this.channel = channel;
        this.position = player.position();
    }

    static FakeClient join(MinecraftServer server, String name) {
        GameProfile profile = UUIDUtil.createOfflineProfile(name);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        player.hasChangedDimension();
        return new FakeClient(player, channel);
    }

    void tick() {
        if (player.hasDisconnected()) {
            return;
        }
        player.connection.chunkSender.onChunkBatchReceivedByClient(64);
        if (player.isChangingDimension()) {
            player.hasChangedDimension();
        }
        channel.runPendingTasks();
        for (Object message; (message = channel.readOutbound()) != null;) {
            read(message);
        }
        if (player.isPassenger()) {
            position = player.position();
            velocity = Vec3.ZERO;
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), false));
        } else {
            position = position.add(velocity);
            send();
        }
        // Minecraft does this from a real connection's tick; a player picks things up in it.
        player.doTick();
    }

    private void send() {
        player.connection.handleMovePlayer(
                new ServerboundMovePlayerPacket.Pos(position.x, position.y, position.z, false));
    }

    private void read(Object message) {
        switch (message) {
            case ClientboundBundlePacket bundle -> bundle.subPackets().forEach(this::read);
            case ClientboundSetEntityMotionPacket motion when motion.getId() == player.getId() ->
                    velocity = new Vec3(motion.getXa(), motion.getYa(), motion.getZa());
            case ClientboundPlayerPositionPacket to -> {
                var relative = to.getRelativeArguments();
                boolean x = relative.contains(RelativeMovement.X);
                boolean y = relative.contains(RelativeMovement.Y);
                boolean z = relative.contains(RelativeMovement.Z);
                position = new Vec3(to.getX() + (x ? position.x : 0), to.getY() + (y ? position.y : 0),
                        to.getZ() + (z ? position.z : 0));
                velocity = new Vec3(x ? velocity.x : 0, y ? velocity.y : 0, z ? velocity.z : 0);
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(to.getId()));
                if (!player.isPassenger()) {
                    send();
                }
            }
            default -> { }
        }
    }
}
