package region02.math;

/**
 * When regions merge and split (spec R3), metres. Horizontal is native x and z, vertical native y.
 *
 * @param projected whether a merge also needs the coasting orbits to stay within the merge
 *        thresholds for {@code minSeconds}
 */
public record Thresholds(double mergeHorizontal, double mergeVertical, double splitHorizontal, double splitVertical,
        boolean projected, double minSeconds) {
    /**
     * Craft are drawn out to about 160 blocks horizontally (REGION-01), so merging at 192 brings
     * players together before either could see the other, and after a split at 320 neither can.
     * Height plays no part in tracking; 224 keeps a merged region inside the space dimension.
     */
    public static final Thresholds DEFAULT = new Thresholds(192, 128, 320, 224, false, 20);

    public Thresholds {
        if (!(mergeHorizontal > 0 && mergeVertical > 0 && splitHorizontal > mergeHorizontal
                && splitVertical > mergeVertical && minSeconds >= 0 && minSeconds <= 600)) {
            throw new IllegalArgumentException("split thresholds must exceed positive merge thresholds, and the "
                    + "minimum time be between 0 and 600 s");
        }
    }

    public Thresholds withProjected(boolean on) {
        return new Thresholds(mergeHorizontal, mergeVertical, splitHorizontal, splitVertical, on, minSeconds);
    }
}
