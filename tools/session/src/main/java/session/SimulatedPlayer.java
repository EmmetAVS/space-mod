package session;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * As much of a client as the server notices, over a connection in memory. It answers teleports, keeps the velocity
 * that the server gives it, and flies in straight lines; it does not walk, fall or collide. A session or the add-on
 * can extend it, above all with {@link #press} for the mod's own keys.
 */
public class SimulatedPlayer implements Hands {
    /** Blocks a tick, about as fast as flying in creative mode. */
    private static final double SPEED = 0.4;

    protected final ServerPlayer player;
    private final EmbeddedChannel channel;
    private final Map<String, Integer> held = new HashMap<>();
    private Vec3 position;
    private Vec3 velocity = Vec3.ZERO;
    private Target goal;
    private int sequence;

    public SimulatedPlayer(MinecraftServer server, String name) {
        GameProfile profile = UUIDUtil.createOfflineProfile(name);
        player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
        player.hasChangedDimension();
        position = player.position();
    }

    final boolean gone() {
        return player.hasDisconnected();
    }

    final void leave(String why) {
        player.connection.disconnect(Component.literal(why));
        player.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(Component.literal(why)));
    }

    /** Once a tick, after everything else the server does in it. */
    protected void tick() {
        if (gone()) {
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
        for (String key : held.keySet().toArray(String[]::new)) {
            if (held.merge(key, -1, Integer::sum) <= 0) {
                held.remove(key);
                press(key, false);
            }
        }
        if (player.isPassenger()) {
            position = player.position();
            velocity = Vec3.ZERO;
            goal = null;
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), false));
        } else {
            if (goal != null) {
                Vec3 to = goal.entity() == null ? goal.place() : goal.entity().position();
                Vec3 way = to.subtract(position);
                if (way.length() <= SPEED) {
                    position = to;
                    goal = null;
                } else {
                    position = position.add(way.normalize().scale(SPEED));
                }
            }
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

    /**
     * A key goes down or comes up. Returns false if this player cannot do what it is for, which is then recorded as
     * not done. The tool knows sneaking, dropping and the hotbar.
     */
    protected boolean press(String key, boolean down) {
        if (key.equals("key.sneak")) {
            sneak(down);
        } else if (key.equals("key.drop")) {
            if (down) {
                drop(false);
            }
        } else if (key.matches("key\\.hotbar\\.[1-9]")) {
            slot(key.charAt(key.length() - 1) - '1');
        } else {
            return false;
        }
        return true;
    }

    @Override
    public void key(String name, int ticks) {
        if (press(name, true)) {
            held.put(name, Math.max(1, ticks));
        } else {
            Out.event("not-done", "who", player.getScoreboardName(), "text",
                    "a simulated player cannot press " + name);
        }
    }

    @Override
    public void look(float yaw, float pitch) {
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(yaw, pitch, false));
    }

    @Override
    public void look(Target at) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, at.at());
    }

    @Override
    public void use(BlockPos block, Direction side) {
        look(Target.block(block));
        Vec3 at = Vec3.atCenterOf(block).add(Vec3.atLowerCornerOf(side.getNormal()).scale(0.5));
        player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                new BlockHitResult(at, side, block, false), ++sequence));
    }

    @Override
    public void use(Entity entity) {
        look(Target.entity(entity));
        player.connection.handleInteract(ServerboundInteractPacket.createInteractionPacket(entity,
                player.isShiftKeyDown(), InteractionHand.MAIN_HAND));
    }

    @Override
    public void attack(BlockPos block) {
        look(Target.block(block));
        player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, block, Direction.UP, ++sequence));
    }

    @Override
    public void attack(Entity entity) {
        look(Target.entity(entity));
        player.connection.handleInteract(ServerboundInteractPacket.createAttackPacket(entity, player.isShiftKeyDown()));
    }

    @Override
    public void drop(boolean all) {
        player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(all
                ? ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS : ServerboundPlayerActionPacket.Action.DROP_ITEM,
                BlockPos.ZERO, Direction.DOWN));
    }

    @Override
    public void sneak(boolean on) {
        player.connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(player, on
                ? ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY
                : ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
    }

    @Override
    public void slot(int slot) {
        player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(slot));
    }

    @Override
    public void move(Target to) {
        goal = to;
        velocity = Vec3.ZERO;
    }
}
