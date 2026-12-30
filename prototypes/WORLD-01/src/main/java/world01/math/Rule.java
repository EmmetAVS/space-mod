package world01.math;

/** When a craft changes sides (spec R3). */
public final class Rule {
    public enum Side { SURFACE, SPACE }

    /**
     * @param up craft at least this high go up
     * @param early craft above this go up if they are faster along the ground than {@code along}
     * @param along metres per second relative to the ground; only slower craft go down
     * @param down craft below this go down
     */
    public record Limits(double up, double early, double along, double down) {
        public static final Limits RMAP_5 = new Limits(3000, 400, 150, 2500);
    }

    /** @param height metres above sea level; @param along speed along the ground, m/s */
    public static Side next(Side now, double height, double along, Limits limits) {
        if (now == Side.SURFACE) {
            return height >= limits.up() || height > limits.early() && along > limits.along()
                    ? Side.SPACE : Side.SURFACE;
        }
        return height < limits.down() && along < limits.along() ? Side.SURFACE : Side.SPACE;
    }

    private Rule() {}
}
