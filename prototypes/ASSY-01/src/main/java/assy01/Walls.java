package assy01;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The held crafts of a level as things a player runs into. A mixin adds them to what the game already asks
 * for, the collision boxes of entities, so that walking, stepping up, jumping, sneaking and the server's
 * check of a player's movement need nothing of their own. Players only: nothing else collides (R13).
 */
public final class Walls {
    /** Time spent answering the client, for R8. */
    public static long clientNanos;
    /** For a test that plays a client: what that client's player collides with, instead of the server's crafts. */
    public static final Map<Entity, Function<AABB, List<AABB>>> OWN_VIEW = new WeakHashMap<>();

    // While the server checks a movement: whose it is.
    private static ServerPlayer checked;

    /** Says whose movement the server is about to check, and with {@code null} that it has. */
    public static void checking(ServerPlayer player) {
        checked = player;
    }

    public static List<VoxelShape> with(Level level, Entity entity, AABB box, List<VoxelShape> usual) {
        if (!(entity instanceof Player player) || player.isSpectator() || box.getSize() < 1e-7) {
            return usual;
        }
        Function<AABB, List<AABB>> view = OWN_VIEW.isEmpty() ? null : OWN_VIEW.get(entity);
        List<AABB> boxes = view == null ? boxes(level, box, entity) : view.apply(box);
        if (boxes.isEmpty()) {
            return usual;
        }
        List<VoxelShape> out = new ArrayList<>(usual);
        boxes.forEach(one -> out.add(Shapes.create(one)));
        return out;
    }

    /** The boxes of held crafts that touch {@code box}. */
    public static List<AABB> boxes(Level level, AABB box) {
        return boxes(level, box, null);
    }

    private static List<AABB> boxes(Level level, AABB box, Entity mover) {
        List<AABB> out = new ArrayList<>();
        if (level instanceof ServerLevel server) {
            for (HeldCraft craft : Crafts.of(server.getServer()).all()) {
                // A movement was worked out against the craft as the client has it. While that may not be as it
                // is here, the check leaves the craft out; the player is taken out of it once the client says.
                if (craft.dimension == server.dimension()
                        && !(mover != null && mover == checked && Aboard.unheard(checked, craft.id))) {
                    craft.solid().boxes(craft.place(), craft.facing(), box, out);
                }
            }
        } else if (level.isClientSide) {
            long began = System.nanoTime();
            Set<CraftEntity> crafts = CraftEntity.onClient();
            for (CraftEntity craft : crafts) {
                if (craft.level() == level) {
                    craft.solid().boxes(craft.solidPlace(), craft.solidFacing(), box, out);
                }
            }
            clientNanos += System.nanoTime() - began;
        }
        return out;
    }

    /** For the server's flying check, which looks for blocks of the world only. */
    public static boolean under(Entity entity) {
        if (!(entity instanceof Player)) {
            return false;
        }
        // Or they stand on what their client still has there.
        return entity instanceof ServerPlayer player && Aboard.unsure(player)
                || !boxes(entity.level(), entity.getBoundingBox().inflate(0.0625).expandTowards(0, -0.55, 0)).isEmpty();
    }

    private Walls() {}
}
