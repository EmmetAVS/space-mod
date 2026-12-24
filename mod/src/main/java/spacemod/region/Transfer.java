package spacemod.region;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.orbit.Vector3;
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
        for (Mover mover : movers) {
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

    void run(RegionChunks chunks) {
        List<ServerPlayer> players = new ArrayList<>();
        List<ShiftMessage.Moved> moved = new ArrayList<>();
        for (Move move : moves) {
            Entity entity = move.mover.entity;
            entity.getSelfAndPassengers().forEach(e -> {
                if (e instanceof ServerPlayer player) {
                    players.add(player);
                }
            });
            moved.add(new ShiftMessage.Moved(entity.getId(),
                    Coordinates.vec3(move.to.position()).subtract(entity.position()),
                    perTick(move.to.velocity().minus(move.mover.velocity))));
        }
        ShiftMessage message = new ShiftMessage(moved);
        for (ServerPlayer player : players) {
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
        chunks.show(destination.level(), players, moves.stream().map(move -> move.mover.entity).toList());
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
            player.setDeltaMovement(velocity);
            if (!player.connection.hasChannel(ShiftMessage.TYPE)) {
                player.connection.send(new ClientboundSetEntityMotionPacket(player));
            }
        } else {
            entity.setPos(to.x(), to.y(), to.z());
            entity.setOldPosAndRot();
            entity.setDeltaMovement(velocity);
            placeRiders(entity);
        }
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
