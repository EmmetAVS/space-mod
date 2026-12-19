package region02.math;

import java.util.Collection;
import spacemod.orbit.Vector3;

/**
 * Anchor slots for distant allocation: a grid 100,000 blocks apart at y 128, filled outwards from
 * the centre, never at the centre itself. A slot is free while no region's anchor is near it.
 */
public final class Slots {
    public static final double SPACING = 100_000;
    public static final double HEIGHT = 128;
    private static final int RINGS = 290;

    public static Vector3 free(Collection<Vector3> anchors) {
        for (int ring = 1; ring <= RINGS; ring++) {
            for (int i = -ring; i <= ring; i++) {
                for (int j = -ring; j <= ring; j++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != ring) {
                        continue;
                    }
                    Vector3 slot = new Vector3(i * SPACING + 0.5, HEIGHT, j * SPACING + 0.5);
                    if (anchors.stream().allMatch(a ->
                            Math.hypot(a.x() - slot.x(), a.z() - slot.z()) > SPACING / 2)) {
                        return slot;
                    }
                }
            }
        }
        throw new IllegalStateException("no free anchor slot");
    }

    private Slots() {}
}
