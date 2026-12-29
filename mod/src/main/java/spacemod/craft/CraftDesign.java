package spacemod.craft;

import java.util.List;
import spacemod.craft.math.Vec;

/**
 * The one spacecraft design, in craft-local block coordinates: origin at the low corner of the
 * bounding box, +y up, +z towards the nose, +x towards the left side. Free of game classes; the
 * client maps each {@link Kind} to a vanilla block.
 */
public final class CraftDesign {
    public enum Kind {
        AIR, HULL, GLASS, PILOT_SEAT, PASSENGER_SEAT
    }

    public static final int WIDTH = 7;
    public static final int HEIGHT = 5;
    public static final int LENGTH = 13;
    public static final Vec CENTRE = new Vec(WIDTH / 2.0, HEIGHT / 2.0, LENGTH / 2.0);

    /** The low corner of each seat's block, by seat number. Seat 0 is the pilot's. */
    public static final List<Vec> SEATS = List.of(
            new Vec(3, 1, 10), new Vec(2, 1, 7), new Vec(4, 1, 7), new Vec(3, 1, 4));

    public static Kind at(int x, int y, int z) {
        if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT || z < 0 || z >= LENGTH) {
            return Kind.AIR;
        }
        for (int seat = 0; seat < SEATS.size(); seat++) {
            Vec s = SEATS.get(seat);
            if (s.x() == x && s.y() == y && s.z() == z) {
                return seat == 0 ? Kind.PILOT_SEAT : Kind.PASSENGER_SEAT;
            }
        }
        boolean side = x == 0 || x == WIDTH - 1;
        boolean front = z == LENGTH - 1;
        if (y == 0 || y == HEIGHT - 1 || z == 0) {
            return Kind.HULL;
        }
        boolean windowHeight = y == 2 || y == 3;
        if (front) {
            return windowHeight && !side ? Kind.GLASS : Kind.HULL;
        }
        if (side) {
            return windowHeight && z >= 3 ? Kind.GLASS : Kind.HULL;
        }
        return Kind.AIR;
    }

    /** From a point in craft-local coordinates to the hull; 0 inside it. */
    public static double distance(Vec local) {
        double x = Math.max(0, Math.max(-local.x(), local.x() - WIDTH));
        double y = Math.max(0, Math.max(-local.y(), local.y() - HEIGHT));
        double z = Math.max(0, Math.max(-local.z(), local.z() - LENGTH));
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Where the eyes of the player in {@code seat} are. */
    public static Vec eye(int seat) {
        return SEATS.get(seat).add(new Vec(0.5, 1.5, 0.5));
    }

    /** Where the middle of the body of a player who has just left {@code seat} is put. */
    public static Vec standing(int seat) {
        Vec s = SEATS.get(seat);
        return new Vec(s.x() + 0.5, 2.2, s.z() + 0.5);
    }

    private CraftDesign() {}
}
