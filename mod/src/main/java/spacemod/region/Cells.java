package spacemod.region;

import java.util.function.Predicate;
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

        /** Where a region in this cell is anchored: the middle of the block at the cell's centre. */
        public Vector3 anchor() {
            return new Vector3(i * WIDTH + 0.5, HEIGHT, j * WIDTH + 0.5);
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
