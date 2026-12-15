package spacemod.sky;

/** Star colour from the catalogue's B-V colour index, by a small table; white without one. */
public final class StarColour {
    private static final double[] BV = {-0.33, 0.0, 0.3, 0.6, 0.8, 1.15, 1.5, 2.0};
    private static final double[][] RGB = {
        {0.61, 0.70, 1.00}, {0.79, 0.84, 1.00}, {0.97, 0.97, 1.00}, {1.00, 0.96, 0.88},
        {1.00, 0.88, 0.70}, {1.00, 0.78, 0.52}, {1.00, 0.65, 0.40}, {1.00, 0.55, 0.32}};

    public static double[] rgb(double colourIndex) {
        if (Double.isNaN(colourIndex)) {
            return new double[] {1, 1, 1};
        }
        double bv = Math.max(BV[0], Math.min(BV[BV.length - 1], colourIndex));
        for (int i = 1; i < BV.length; i++) {
            if (bv <= BV[i]) {
                double f = (bv - BV[i - 1]) / (BV[i] - BV[i - 1]);
                return new double[] {
                    RGB[i - 1][0] + f * (RGB[i][0] - RGB[i - 1][0]),
                    RGB[i - 1][1] + f * (RGB[i][1] - RGB[i - 1][1]),
                    RGB[i - 1][2] + f * (RGB[i][2] - RGB[i - 1][2])};
            }
        }
        return RGB[RGB.length - 1].clone();
    }

    private StarColour() {}
}
