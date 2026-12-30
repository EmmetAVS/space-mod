package spacemod.region;

import java.util.function.Predicate;
import spacemod.frames.AstroState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;

/**
 * The space dimension divided into squares (REGION-04, Terms). Each region has a cell of its own;
 * the centre cell is the parking area, where coordinates are plain Minecraft.
 */
public final class Cells {
    public static final double WIDTH = 100_000;
    /** The height at which regions are anchored. */
    public static final double HEIGHT = 128;
    /** The outermost ring whose cells lie inside the world border. */
    private static final int RINGS = 299;

    /** One square, by its steps from the parking area. */
    public record Cell(int i, int j) {
        public static final Cell PARKING = new Cell(0, 0);

        /** The point at height {@link #HEIGHT} within 1 block of which a region is anchored (R1). */
        public Vector3 centre() {
            return new Vector3(i * WIDTH, HEIGHT, j * WIDTH);
        }

        /**
         * The middle of the block beside the centre: the anchor of a region that nothing comes into,
         * and the place by which the cell's chunk is asked for.
         */
        public Vector3 anchor() {
            return centre().plus(new Vector3(0.5, 0, 0.5));
        }

        /**
         * An anchor for a region of {@code origin} in this cell with which what comes into it from
         * {@code from} moves by a whole number of blocks along each axis, so that what Minecraft holds
         * on the block grid keeps its place (REGION-04 R4). It is within half a block of
         * {@link #centre()} along each axis, so less than 1 block from it.
         *
         * @param origin of the same time as {@code from}'s, about any body
         */
        public Vector3 anchor(RegionFrame from, AstroState origin) {
            Vector3 centre = centre();
            Vector3 shift = new RegionFrame(centre, origin)
                    .toNative(Member.in(origin.body(), from.origin())).position().minus(from.anchor());
            return centre.plus(new Vector3(Math.rint(shift.x()) - shift.x(), Math.rint(shift.y()) - shift.y(),
                    Math.rint(shift.z()) - shift.z()));
        }

        public boolean contains(double x, double z) {
            return of(x, z).equals(this);
        }
    }

    public static Cell of(double x, double z) {
        return new Cell((int) Math.floor(x / WIDTH + 0.5), (int) Math.floor(z / WIDTH + 0.5));
    }

    public static Cell of(Vector3 position) {
        return of(position.x(), position.z());
    }

    /**
     * A cell that {@code free} accepts, from the ring nearest the parking area that has one.
     *
     * @throws IllegalStateException if there is none in the whole dimension
     */
    public static Cell nearest(Predicate<Cell> free) {
        for (int ring = 1; ring <= RINGS; ring++) {
            for (int i = -ring; i <= ring; i++) {
                boolean side = Math.abs(i) == ring;
                for (int j = -ring; j <= ring; j += side ? 1 : 2 * ring) {
                    Cell cell = new Cell(i, j);
                    if (free.test(cell)) {
                        return cell;
                    }
                }
            }
        }
        throw new IllegalStateException("no free cell in the space dimension");
    }

    private Cells() {}
}
