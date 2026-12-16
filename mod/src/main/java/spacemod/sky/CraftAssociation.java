package spacemod.sky;

import java.util.Collection;
import java.util.UUID;

/**
 * Which craft, if any, a player's sky comes from (FLY-01 R5). This is the only place that knows how
 * a craft is chosen; the REGION nodes are expected to replace it with the player's flight region.
 */
public final class CraftAssociation {
    public static final double RANGE = 128;

    /** A craft loaded on the client; {@code distance} is from the player to its centre, in blocks. */
    public record Seen(UUID id, double distance, boolean orbiting) {}

    private UUID associated;

    /** The player left the space dimension or the world. */
    public void reset() {
        associated = null;
    }

    /**
     * Once per client tick while the player is in the space dimension.
     *
     * @param seatedIn the ID of the craft the player is sitting in, or null
     * @param loaded every craft loaded for this client
     */
    public void update(UUID seatedIn, Collection<Seen> loaded) {
        if (seatedIn != null) {
            associated = seatedIn;
            return;
        }
        if (associated != null) {
            for (Seen craft : loaded) {
                if (craft.id().equals(associated) && craft.distance() <= RANGE) {
                    return;
                }
            }
            associated = null;
        }
        Seen nearest = null;
        for (Seen craft : loaded) {
            if (craft.orbiting() && craft.distance() <= RANGE && (nearest == null || before(craft, nearest))) {
                nearest = craft;
            }
        }
        if (nearest != null) {
            associated = nearest.id();
        }
    }

    private static boolean before(Seen a, Seen b) {
        // By the ID as text: UUID's own ordering compares its halves as signed numbers.
        return a.distance() < b.distance()
                || a.distance() == b.distance() && a.id().toString().compareTo(b.id().toString()) < 0;
    }

    /** The associated craft, orbiting or not, or null. */
    public UUID associated() {
        return associated;
    }

    /** The craft to draw the sky from: the associated one if it is orbiting, else null. */
    public UUID source(Collection<Seen> loaded) {
        for (Seen craft : loaded) {
            if (craft.id().equals(associated) && craft.orbiting()) {
                return associated;
            }
        }
        return null;
    }
}
