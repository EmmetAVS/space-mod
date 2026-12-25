package assy01.test;

import assy01.Carry;
import assy01.CraftEntity;
import assy01.Crafts;
import assy01.HeldCraft;
import assy01.Rider;
import assy01.Walls;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.connection.ConnectionType;

/**
 * The client of a player without a window, as far as moving goes: its own player, moved by the game's own
 * physics against its own copy of each craft, built from the bytes the server sends; the prototype's
 * {@link Rider}; movement packets that go through the server's real check; and a delay each way.
 *
 * <p>Not covered: the hooks of {@code client/Riding}, and blocks of the world reaching the client late.
 * The tests and the headless rehearsal of the requester's session use it.
 */
public final class SimClient {
    public final ServerPlayer server;
    /** The client's player. It is in no level's list: only its moving is used. */
    final ServerPlayer body;
    final Map<Integer, CraftEntity> crafts = new HashMap<>();
    private final Rider rider = new Rider();
    private final int delay;
    private final ArrayDeque<Runnable> toClient = new ArrayDeque<>();
    private final ArrayDeque<Integer> toClientDue = new ArrayDeque<>();
    private final ArrayDeque<Runnable> toServer = new ArrayDeque<>();
    private final ArrayDeque<Integer> toServerDue = new ArrayDeque<>();
    private final Map<Integer, Integer> entities = new HashMap<>();
    private final Map<BlockPos, List<AABB>> seen = new HashMap<>();
    private int now;
    /** Until the server has said where it is, a client's player does not move. */
    private boolean loading = true;
    /** The player's speed downwards, as the game keeps it: gravity after each move. */
    private double fall = -0.0784;
    /** Times the server has put the player somewhere since {@link #settled}. */
    public int put;
    int held;
    boolean jump;
    /** Time the last tick took on each side over the player's moving, for measuring. */
    public long clientNanos;
    public long serverNanos;

    public SimClient(ServerPlayer server, int delay) {
        this.server = server;
        this.delay = delay;
        ServerLevel level = server.serverLevel();
        body = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "body"),
                ClientInformation.createDefault());
        body.setPos(server.position());
        Walls.OWN_VIEW.put(body, box -> {
            List<AABB> out = new ArrayList<>();
            seen.values().forEach(boxes -> boxes.stream().filter(box::intersects).forEach(out::add));
            crafts.values().forEach(c -> c.solid().boxes(c.solidPlace(), c.solidFacing(), box, out));
            return out;
        });
    }

    /** Takes what the server has just sent; it arrives {@code delay} ticks later. */
    void drain() {
        Object sent;
        while ((sent = Players.channel(server).readOutbound()) != null) {
            take(sent);
        }
    }

    private void take(Object packet) {
        if (packet instanceof BundlePacket<?> bundle) {
            bundle.subPackets().forEach(this::take);
        } else if (packet instanceof ClientboundAddEntityPacket add) {
            Entity entity = server.serverLevel().getEntity(add.getId());
            if (entity instanceof CraftEntity craft) {
                CraftEntity copy = copy(craft);
                entities.put(add.getId(), copy.craft());
                later(() -> crafts.put(copy.craft(), copy));
            }
        } else if (packet instanceof ClientboundRemoveEntitiesPacket remove) {
            remove.getEntityIds().forEach((int id) -> {
                Integer craft = entities.remove(id);
                if (craft != null) {
                    later(() -> crafts.remove(craft));
                }
            });
        } else if (packet instanceof ClientboundPlayerPositionPacket position) {
            later(() -> {
                loading = false;
                put++;
                fall = 0;
                body.setPos(position.getX(), position.getY(), position.getZ());
                toServer(() -> {
                    server.connection.handleAcceptTeleportPacket(
                            new ServerboundAcceptTeleportationPacket(position.getId()));
                });
                send(body.position(), false);
            });
        } else if (packet instanceof ClientboundKeepAlivePacket alive) {
            toServer(() -> server.connection.handleKeepAlive(new ServerboundKeepAlivePacket(alive.getId())));
        } else if (packet instanceof ClientboundBlockUpdatePacket update) {
            gone(update.getPos());
        } else if (packet instanceof ClientboundSectionBlocksUpdatePacket update) {
            update.runUpdates((pos, state) -> gone(pos));
        } else if (packet instanceof ClientboundChunkBatchFinishedPacket) {
            // Or the server stops sending chunks, and with them the entities in them.
            toServer(() -> server.connection.handleChunkBatchReceived(new ServerboundChunkBatchReceivedPacket(64)));
        } else if (packet instanceof ClientboundCustomPayloadPacket payload) {
            switch (payload.payload()) {
                case Carry.Pose pose -> later(() -> rider.pose(pose));
                case Carry.Dropped dropped -> later(() -> rider.dropped(crafts::get));
                case Carry.Hold hold -> later(() -> rider.hold(body, hold, crafts::get, this::say));
                default -> { }
            }
        }
    }

    /** The craft as this client has it: from the very bytes. */
    private CraftEntity copy(CraftEntity craft) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                server.registryAccess(), ConnectionType.NEOFORGE);
        craft.writeSpawnData(buffer);
        CraftEntity copy = new CraftEntity(craft.getType(), server.serverLevel());
        copy.readSpawnData(buffer);
        return copy;
    }

    private void later(Runnable action) {
        toClient.add(action);
        toClientDue.add(now + delay);
    }

    private void toServer(Runnable action) {
        toServer.add(action);
        toServerDue.add(now + delay);
    }

    private void send(Vec3 at, boolean onGround) {
        ServerboundMovePlayerPacket packet = new ServerboundMovePlayerPacket.Pos(at.x, at.y, at.z, onGround);
        toServer(() -> server.connection.handleMovePlayer(packet));
    }

    /**
     * One tick of both sides.
     *
     * @param walk how far the player tries to walk this tick
     */
    public void tick(Vec3 walk) {
        now++;
        drain();
        long began = System.nanoTime();
        deliver(toServer, toServerDue);
        // The server's own tick for this connection, the flying check with it.
        server.connection.tick();
        serverNanos = System.nanoTime() - began;
        clientNanos = 0;
        drain();
        deliver(toClient, toClientDue);
        if (loading) {
            return;
        }
        if (rider.held(crafts::containsKey)) {
            held++;
        } else {
            if (jump && body.onGround()) {
                fall = 0.42;
                jump = false;
            }
            long moving = System.nanoTime();
            body.move(MoverType.SELF, new Vec3(walk.x, fall, walk.z));
            clientNanos = System.nanoTime() - moving;
            if (body.verticalCollision) {
                fall = 0;
            }
            fall = (fall - 0.08) * 0.98;
            send(body.position(), body.onGround());
        }
        rider.apply(body, crafts::get, this::say);
    }

    /**
     * A tick in which the player is left to the server: the client only hears, answers and goes where it is
     * put or carried.
     */
    public void follow() {
        now++;
        drain();
        deliver(toServer, toServerDue);
        // As every server tick does; without it the server measures movement from where it began.
        server.connection.tick();
        drain();
        deliver(toClient, toClientDue);
        rider.apply(body, crafts::get, this::say);
    }

    private void deliver(ArrayDeque<Runnable> actions, ArrayDeque<Integer> due) {
        while (!actions.isEmpty() && due.peek() <= now) {
            due.poll();
            actions.poll().run();
        }
    }

    /** The client's player. */
    public Vec3 position() {
        return body.position();
    }

    private void say(CustomPacketPayload message) {
        switch (message) {
            case Carry.Carried carried -> toServer(() -> assy01.Aboard.carried(server, carried.delta(), carried.epoch()));
            case Carry.Heard heard -> toServer(() -> assy01.Aboard.heard(server, heard.number()));
            default -> throw new IllegalStateException("not said by a client: " + message);
        }
    }

    /**
     * Blocks that are about to leave the world. The client goes on seeing them until the server's word of
     * it arrives, which is after the word of the craft: its world is otherwise the server's own.
     */
    void stillSees(Iterable<BlockPos> blocks) {
        for (BlockPos pos : blocks) {
            VoxelShape shape = server.serverLevel().getBlockState(pos).getCollisionShape(server.serverLevel(), pos);
            if (!shape.isEmpty()) {
                seen.put(pos.immutable(), shape.toAabbs().stream().map(box -> box.move(pos)).toList());
            }
        }
    }

    private void gone(BlockPos pos) {
        BlockPos at = pos.immutable();
        later(() -> seen.remove(at));
    }

    /** Forgets how it got where it is. */
    void settled() {
        put = 0;
    }

    /** Where the server has the player against where the client does, once everything has arrived. */
    double apart() {
        return server.position().distanceTo(body.position());
    }

    /** A client that stays where it is, with nothing to stand on: what the flying check is for. */
    void hover() {
        now++;
        drain();
        while (!toClient.isEmpty()) {
            toClientDue.poll();
            toClient.poll().run();
        }
        send(body.position(), false);
        while (!toServer.isEmpty()) {
            toServerDue.poll();
            toServer.poll().run();
        }
        server.connection.tick();
    }

    public boolean connected() {
        return server.server.getPlayerList().getPlayers().contains(server);
    }

    /** Whether the client's player is inside a block of the world or of a craft it has. */
    public boolean inside() {
        return !server.serverLevel().noCollision(body, body.getBoundingBox().deflate(1e-4));
    }

    HeldCraft only() {
        return Crafts.of(server.server).all().iterator().next();
    }

    void leave() {
        Walls.OWN_VIEW.remove(body);
        if (connected()) {
            Players.leave(server);
        }
    }
}
