package assy01;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The client's part for its own player on a held craft: see {@link Aboard}. It names no client class, so
 * that a test can be the client.
 */
public final class Rider {
    /** The longest a player is kept waiting for a craft that does not come. */
    private static final int LONGEST = 200;

    private final List<Carry.Pose> waiting = new ArrayList<>();
    private Carry.Hold hold;
    private int held;
    // The number of the last pose taken in, and of the last one the server was told of.
    private int taken;
    private int said;

    public void pose(Carry.Pose pose) {
        waiting.add(pose);
    }

    /**
     * The server says where the player is: that counts every carry it has sent so far, so those still
     * waiting here are answered and not made.
     */
    public void hold(Player player, Carry.Hold message, IntFunction<CraftEntity> crafts,
            Consumer<CustomPacketPayload> reply) {
        for (Carry.Pose pose : waiting) {
            receive(crafts, pose);
            if (pose.carried()) {
                reply.accept(new Carry.Carried(pose.delta(), pose.epoch()));
            }
        }
        waiting.clear();
        player.setPos(message.at());
        player.setDeltaMovement(Vec3.ZERO);
        hold = message;
        held = 0;
    }

    /** What has not been carried yet is not to be: the craft's new place counts, the player's does not. */
    public void dropped(IntFunction<CraftEntity> crafts) {
        waiting.forEach(pose -> receive(crafts, pose));
        waiting.clear();
    }

    /** Asked before the player's tick: true while the player is to stay as they are. */
    public boolean held(IntPredicate there) {
        if (hold == null) {
            return false;
        }
        held++;
        if (held > LONGEST || held > hold.ticks() && (hold.craft() == 0 || there.test(hold.craft()))) {
            hold = null;
            return false;
        }
        return true;
    }

    /**
     * After the tick: the crafts go where they now are, and the player with theirs, in one step, so that both
     * are drawn going there together.
     */
    public void apply(Player player, IntFunction<CraftEntity> crafts, Consumer<CustomPacketPayload> reply) {
        for (Carry.Pose pose : waiting) {
            receive(crafts, pose);
            if (pose.carried()) {
                player.setPos(player.position().add(pose.delta()));
                reply.accept(new Carry.Carried(pose.delta(), pose.epoch()));
            }
        }
        waiting.clear();
        // Only here, after the player's tick: what that tick sent was worked out against the crafts as they were.
        if (taken > said) {
            said = taken;
            reply.accept(new Carry.Heard(said));
        }
    }

    private void receive(IntFunction<CraftEntity> crafts, Carry.Pose pose) {
        taken = Math.max(taken, pose.number());
        CraftEntity craft = crafts.apply(pose.craft());
        if (craft != null) {
            craft.receive(pose.center(), pose.attitude(), pose.carried());
        }
    }

    public void reset() {
        waiting.clear();
        hold = null;
        taken = 0;
        said = 0;
    }
}
