package session;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Acts in a player's own client, which looks, presses its keys and moves as if somebody sat there. */
final class ClientHands implements Hands {
    private final ServerPlayer player;

    ClientHands(ServerPlayer player) {
        this.player = player;
    }

    private void send(String what, String name, int ticks, float yaw, float pitch, Target target, BlockPos block,
            Direction side) {
        Vec3 place = target == null ? null : target.place();
        Messages.send(player, "do", new Messages.Do(what, name, ticks, yaw, pitch,
                target == null || target.entity() == null ? -1 : target.entity().getId(),
                place == null ? null : new double[] {place.x, place.y, place.z},
                block == null ? null : new int[] {block.getX(), block.getY(), block.getZ()},
                side == null ? 1 : side.get3DDataValue()));
    }

    @Override
    public void look(float yaw, float pitch) {
        send("look", "", 0, yaw, pitch, null, null, null);
    }

    @Override
    public void look(Target at) {
        send("look-at", "", 0, 0, 0, at, null, null);
    }

    @Override
    public void key(String name, int ticks) {
        send("key", name, Math.max(1, ticks), 0, 0, null, null, null);
    }

    @Override
    public void use(BlockPos block, Direction side) {
        send("use", "", 0, 0, 0, null, block, side);
    }

    @Override
    public void use(Entity entity) {
        send("use", "", 0, 0, 0, Target.entity(entity), null, null);
    }

    @Override
    public void attack(BlockPos block) {
        send("attack", "", 0, 0, 0, null, block, Direction.UP);
    }

    @Override
    public void attack(Entity entity) {
        send("attack", "", 0, 0, 0, Target.entity(entity), null, null);
    }

    @Override
    public void drop(boolean all) {
        send("drop", all ? "all" : "", 0, 0, 0, null, null, null);
    }

    @Override
    public void sneak(boolean on) {
        send("sneak", on ? "on" : "off", 0, 0, 0, null, null, null);
    }

    @Override
    public void slot(int slot) {
        send("key", "key.hotbar." + (slot + 1), 1, 0, 0, null, null, null);
    }

    @Override
    public void move(Target to) {
        send("move", "", 0, 0, 0, to, null, null);
    }
}
