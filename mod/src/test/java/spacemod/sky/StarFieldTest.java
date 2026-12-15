package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.sky.StarCatalog.Star;

class StarFieldTest {
    @Test
    void quadCentreIsTheCataloguedDirectionAndIndependentOfAnyViewer() {
        List<Star> stars = List.of(
                new Star(1, StarCatalog.fromEquatorial(101.287, -16.716), -1.44, 0.009),
                new Star(2, StarCatalog.fromEquatorial(37.95, 89.26), 1.97, 0.636),
                new Star(3, StarCatalog.fromEquatorial(10.0, -89.9), 6.5, Double.NaN));
        float[] v = StarField.build(stars);
        for (int s = 0; s < stars.size(); s++) {
            double x = 0, y = 0, z = 0;
            for (int c = 0; c < 4; c++) {
                int o = (s * 4 + c) * StarField.FLOATS_PER_VERTEX;
                x += v[o];
                y += v[o + 1];
                z += v[o + 2];
            }
            SkyVector centre = new SkyVector(x, y, z).normalized();
            SkyVector want = stars.get(s).direction().toNative();
            double sep = Math.toDegrees(Math.acos(Math.min(1.0, centre.dot(want))));
            assertTrue(sep < 0.001, "star " + s + " off by " + sep);
        }
    }

    @Test
    void brighterStarsAreNeverSmallerOrFainter() {
        for (double m = 6.5; m > -2; m -= 0.1) {
            assertTrue(StarField.brightness(m - 0.1) >= StarField.brightness(m));
            assertTrue(StarField.radiusDegrees(m - 0.1) >= StarField.radiusDegrees(m));
        }
    }

    @Test
    void colourFollowsColourIndexAndDefaultsToWhite() {
        assertEquals(1.0, StarColour.rgb(Double.NaN)[2]);
        double[] blue = StarColour.rgb(-0.3), red = StarColour.rgb(1.8);
        assertTrue(blue[2] > blue[0]);
        assertTrue(red[0] > red[2]);
        double[] clamped = StarColour.rgb(9.0);
        assertEquals(1.0, clamped[0], 1e-9);
    }
}
