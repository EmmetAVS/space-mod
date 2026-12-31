package spacetest;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import session.Stage;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.region.Region;
import spacemod.region.RegionManager;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/** What sessions of this mod often ask. A craft is known by the first eight characters of its ID. */
public final class Space {
    public static final String ID = "spacemod:space";

    static String brief(UUID id) {
        return id.toString().substring(0, 8);
    }

    /** The craft's entity, or null if its chunk is not loaded. */
    public static CraftEntity craft(Stage s, String id) {
        for (var entity : s.level(ID).getAllEntities()) {
            if (entity instanceof CraftEntity craft && !craft.isRemoved() && brief(craft.craftId()).equals(id)) {
                return craft;
            }
        }
        return null;
    }

    public static boolean exists(Stage s, String id) {
        return Universe.of(s.server()).crafts().stream().anyMatch(craft -> brief(craft.id()).equals(id));
    }

    static CraftRecord record(Stage s, String id) {
        for (CraftRecord craft : Universe.of(s.server()).crafts()) {
            if (brief(craft.id()).equals(id)) {
                return craft;
            }
        }
        throw new IllegalArgumentException("there is no craft " + id);
    }

    /** x, y, z (m) and vx, vy, vz (m/s) of a craft in orbit, about its body in astronomical axes. */
    public static double[] state(Stage s, String id) {
        CoastingOrbit orbit = record(s, id).orbit();
        if (orbit == null || !(orbit.stateAt(Universe.of(s.server()).micros()) instanceof CoastingOrbit.At at)) {
            throw new IllegalStateException("craft " + id + " has no state");
        }
        var p = at.state().state().position();
        var v = at.state().state().velocity();
        return new double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()};
    }

    /** Between two craft's centres (m). */
    public static double apart(Stage s, String a, String b) {
        double[] p = state(s, a);
        double[] q = state(s, b);
        return Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]));
    }

    /** Puts a craft on the orbit through a state as {@link #state} gives it, about the Earth. */
    public static void orbit(Stage s, String id, double... state) {
        s.command(String.format(Locale.ROOT, "spacemod craft orbit %s earth state %s %s %s %s %s %s", id, state[0],
                state[1], state[2], state[3], state[4], state[5]));
    }

    public static boolean isIn(Stage s, String player, String craft) {
        return s.player(player).getVehicle() instanceof CraftEntity in && brief(in.craftId()).equals(craft);
    }

    /** Puts a player into the space dimension, flying. */
    public static void put(Stage s, String player, Vec3 at, float yaw) {
        s.put(player, ID, at, yaw);
    }

    /** Whether the player is in a region. True for a product from before regions. */
    public static boolean inRegion(ServerPlayer player) {
        try {
            return RegionManager.of(player.getServer()).regionOf(player) != null;
        } catch (LinkageError e) {
            return true;
        }
    }

    /** The place in Minecraft that the player's region is laid out around. */
    public static Vec3 anchor(ServerPlayer player) {
        Region region = RegionManager.of(player.getServer()).regionOf(player);
        return new Vec3(region.anchor().x(), region.anchor().y(), region.anchor().z());
    }

    private Space() {}
}
