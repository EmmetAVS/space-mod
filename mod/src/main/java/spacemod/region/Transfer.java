package spacemod.region;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;
import spacemod.universe.StructureRecord;
import spacemod.region.Halt.Kind;
import spacemod.region.Halt.Step;

/**
 * The one procedure for every change of region, anchor or origin (REGION-04 R4). It moves entities to
 * where their states are in another frame, all in one tick, and changes none of the states. The order
 * of the steps is what keeps a jump unseen: clients are told, entities move, every moved player's view
 * is brought up to date with the chunks sent ahead, and only then does the tracker look.
 */
public final class Transfer {
    /**
     * Something to be moved, with whatever rides it.
     *
     * @param velocity its velocity in Minecraft (m/s) before the move
     */
    public record Mover(Entity entity, AstroState state, Vector3 velocity) {}

    private record Move(Mover mover, NativeState to) {}

    private final Destination destination;
    private final Kind kind;
    private final List<Move> moves = new ArrayList<>();

    /**
     * @throws IllegalArgumentException if the destination is not in the dimension the movers are in.
     *     Crossing between dimensions needs more than this procedure (WORLD-04)
     */
    public Transfer(Destination destination, Collection<Mover> movers, Kind kind) {
        this.destination = destination;
        this.kind = kind;
        for (Mover mover : movers) {
            if (mover.entity.level() != destination.level()) {
                throw new IllegalArgumentException("a transfer cannot take " + mover.entity + " from "
                        + mover.entity.level().dimension().location() + " to "
                        + destination.level().dimension().location());
            }
        }
        Set<Entity> seen = new HashSet<>();
        for (Mover mover : movers) {
            if (!seen.add(mover.entity)) {
                continue; // A boat with two players is each one's vehicle and a thing too.
            }
            moves.add(new Move(mover, destination.frame().toNative(
                    Member.in(destination.frame().origin().body(), mover.state))));
        }
    }

    /** Where everything will be, to ask for the chunks there. */
    public List<Vector3> arrivals() {
        return moves.stream().map(move -> move.to.position()).toList();
    }

    /**
     * Asks for the chunks at the arrivals. Until this gives true nothing has changed, and the transfer
     * is decided and made anew in the next tick.
     */
    boolean ready(RegionChunks chunks, Object request) {
        return moves.isEmpty() || chunks.ready(destination.level(), request, arrivals(), kind);
    }

    /**
     * What clients are told before anything moves.
     *
     * @param into whether the destination's frame is a region's
     * @param structure that region's structure, or null
     */
    public ShiftMessage message(boolean into, StructureRecord structure) {
        List<ShiftMessage.Moved> moved = new ArrayList<>();
        for (Move move : moves) {
            Entity entity = move.mover.entity;
            Vec3 shift = Coordinates.vec3(move.to.position()).subtract(entity.position());
            moved.add(new ShiftMessage.Moved(entity.getId(), shift,
                    perTick(move.to.velocity().minus(move.mover.velocity)), Told.looked(entity).add(shift)));
        }
        RegionFrame to = destination.frame();
        return new ShiftMessage(moved, into ? Optional.of(RegionMessage.content(
                to.anchor(), new CoastingOrbit(to.origin(), Bodies.CATALOG), structure)) : Optional.empty());
    }

    void run(RegionChunks chunks, boolean into, StructureRecord structure) {
        List<ServerPlayer> players = new ArrayList<>();
        // Also whoever sees something that is moved without being moved.
        Set<ServerPlayer> watching = new LinkedHashSet<>();
        for (Move move : moves) {
            Entity entity = move.mover.entity;
            entity.getSelfAndPassengers().forEach(e -> {
                if (e instanceof ServerPlayer player) {
                    players.add(player);
                }
            });
            ChunkMap.TrackedEntity tracked = Told.tracked(entity);
            if (tracked != null) {
                tracked.seenBy.forEach(connection -> watching.add(connection.getPlayer()));
            }
        }
        watching.addAll(players);
        ShiftMessage message = message(into, structure);
        for (ServerPlayer player : watching) {
            // Not every connection has the channel; game tests log players in without one.
            if (player.connection.hasChannel(ShiftMessage.TYPE)) {
                PacketDistributor.sendToPlayer(player, message);
            }
        }
        for (int i = 0; i < moves.size(); i++) {
            move(moves.get(i));
            if (i == 0) {
                Halt.at(kind, Step.MOVING);
            }
        }
        for (int i = 0; i < moves.size(); i++) {
            tell(moves.get(i).mover.entity, message.moved().get(i).told());
        }
        chunks.show(destination.level(), players, moves.stream().map(move -> move.mover.entity).toList());
    }

    /**
     * Whatever the tracker sends from now on is relative to what the message has told, and so is what a
     * client that starts to see the entity is told. The tracker looks again in the next tick.
     */
    private static void tell(Entity entity, Vec3 told) {
        Told.tell(entity, told);
        entity.getIndirectPassengers().forEach(rider -> Told.tell(rider, rider.trackingPosition()));
        entity.getSelfAndPassengers().forEach(e -> e.hasImpulse = true);
        ChunkMap.TrackedEntity tracked = Told.tracked(entity);
        if (tracked == null) {
            return;
        }
        for (ServerPlayerConnection connection : tracked.seenBy) {
            if (!connection.getPlayer().connection.hasChannel(ShiftMessage.TYPE)) {
                connection.send(teleport(entity, told));
                connection.send(new ClientboundSetEntityMotionPacket(entity));
            }
        }
    }

    /** Minecraft makes this packet only for where the entity is. */
    private static ClientboundTeleportEntityPacket teleport(Entity entity, Vec3 to) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeVarInt(entity.getId());
        buffer.writeVec3(to);
        buffer.writeByte((byte) (entity.getYRot() * 256 / 360));
        buffer.writeByte((byte) (entity.getXRot() * 256 / 360));
        buffer.writeBoolean(entity.onGround());
        return ClientboundTeleportEntityPacket.STREAM_CODEC.decode(buffer);
    }

    private static void move(Move move) {
        Entity entity = move.mover.entity;
        Vector3 to = move.to.position();
        Vec3 velocity = perTick(move.to.velocity());
        if (entity instanceof CraftEntity craft) {
            craft.placeAt(Coordinates.vec(to));
        } else if (entity instanceof ServerPlayer player) {
            // Relative, so that the client keeps its own motion and interpolation through it.
            player.connection.teleport(to.x(), to.y(), to.z(), player.getYRot(), player.getXRot(),
                    RelativeMovement.ALL);
            // Else Minecraft takes the client's next packets for movement from the old place, refuses
            // them and puts the player back with a teleport that stops them.
            player.connection.resetPosition();
            player.setDeltaMovement(velocity);
            if (!player.connection.hasChannel(ShiftMessage.TYPE)) {
                player.connection.send(new ClientboundSetEntityMotionPacket(player));
            }
        } else {
            Vec3 at = Coordinates.vec3(to);
            if (entity instanceof BlockAttachedEntity attached) {
                at = onGrid(attached, at.subtract(entity.position()));
            }
            entity.setPos(at.x, at.y, at.z);
            entity.setOldPosAndRot();
            entity.setDeltaMovement(velocity);
            placeRiders(entity);
            if (entity.getControllingPassenger() instanceof ServerPlayer driver) {
                hasMoved(driver.connection, entity);
            }
        }
    }

    /**
     * What to give {@code setPos} of an item frame, painting or leash knot that moves by {@code shift}.
     * Minecraft keeps only the block that it is given, and a painting with an even side has its own
     * position on a block's edge, so it is the middle of the block that it is attached to, moved by
     * whole blocks.
     */
    public static Vec3 onGrid(BlockAttachedEntity entity, Vec3 shift) {
        return Vec3.atCenterOf(entity.getPos().offset((int) Math.round(shift.x), (int) Math.round(shift.y),
                (int) Math.round(shift.z)));
    }

    /** What {@code resetPosition} is for a player on foot. */
    private static void hasMoved(ServerGamePacketListenerImpl connection, Entity vehicle) {
        connection.vehicleFirstGoodX = vehicle.getX();
        connection.vehicleFirstGoodY = vehicle.getY();
        connection.vehicleFirstGoodZ = vehicle.getZ();
        connection.vehicleLastGoodX = vehicle.getX();
        connection.vehicleLastGoodY = vehicle.getY();
        connection.vehicleLastGoodZ = vehicle.getZ();
    }

    private static void placeRiders(Entity vehicle) {
        for (Entity rider : vehicle.getPassengers()) {
            vehicle.positionRider(rider);
            rider.setOldPosAndRot();
            placeRiders(rider);
        }
    }

    static Vec3 perTick(Vector3 perSecond) {
        return Coordinates.vec3(perSecond.scale(0.05));
    }
}
