package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import spacemod.sky.StarCatalog.Star;

class StarCatalogTest {
    private static List<Star> load() throws Exception {
        try (InputStream in = StarCatalogTest.class.getResourceAsStream("/assets/spacemod/sky/stars.csv")) {
            assertNotNull(in, "stars.csv is bundled");
            return StarCatalog.parse(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static double[] eclipticDegrees(SkyVector d) {
        return new double[] {
            (Math.toDegrees(Math.atan2(d.y(), d.x())) + 360) % 360,
            Math.toDegrees(Math.asin(d.z()))};
    }

    private static void assertStar(List<Star> stars, int id, double lon, double lat) {
        Star s = stars.stream().filter(x -> x.id() == id).findFirst().orElseThrow();
        double[] got = eclipticDegrees(s.direction());
        // Angular separation from the published ecliptic position, below 0.05 degrees.
        SkyVector want = new SkyVector(Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(lon)),
                Math.cos(Math.toRadians(lat)) * Math.sin(Math.toRadians(lon)),
                Math.sin(Math.toRadians(lat)));
        double sep = Math.toDegrees(Math.acos(Math.min(1.0, want.dot(s.direction()))));
        assertTrue(sep < 0.05, "star " + id + " at " + got[0] + ", " + got[1] + " is " + sep
                + " degrees from " + lon + ", " + lat);
    }

    @Test
    void holdsExactlyTheBrightStars() throws Exception {
        List<Star> stars = load();
        assertEquals(8920, stars.size());
        assertTrue(stars.stream().allMatch(s -> s.magnitude() <= 6.5));
        assertTrue(stars.stream().allMatch(s -> Math.abs(s.direction().length() - 1) < 1e-12));
        assertEquals(40, stars.stream().filter(s -> Double.isNaN(s.colourIndex())).count());
        // The Sun (HYG id 0, magnitude -26.7) is excluded.
        assertTrue(stars.stream().noneMatch(s -> s.id() == 0));
    }

    @Test
    void namedStarsAgreeWithPublishedPositions() throws Exception {
        List<Star> stars = load();
        assertStar(stars, 32263, 104.08, -39.61); // Sirius
        assertStar(stars, 11734, 88.57, 66.10);   // Polaris
        assertStar(stars, 90979, 285.32, 61.73);  // Vega
        assertStar(stars, 27919, 88.75, -16.03);  // Betelgeuse
    }

    @Test
    void equatorialConversionTurnsAboutXByTheObliquity() {
        SkyVector pole = StarCatalog.fromEquatorial(0, 90);
        double eps = Math.toRadians(23.439291111);
        assertEquals(0, pole.x(), 1e-12);
        assertEquals(Math.sin(eps), pole.y(), 1e-12);
        assertEquals(Math.cos(eps), pole.z(), 1e-12);
        SkyVector equinox = StarCatalog.fromEquatorial(0, 0);
        assertEquals(1, equinox.x(), 1e-12);
    }

    @Test
    void mapsAreAtLeast2048By1024AndNoticeIsBundled() throws Exception {
        for (String name : new String[] {"earth", "moon"}) {
            try (InputStream in = getClass().getResourceAsStream(
                    "/assets/spacemod/textures/sky/" + name + ".png")) {
                assertNotNull(in, name + ".png is bundled");
                BufferedImage image = ImageIO.read(in);
                assertTrue(image.getWidth() >= 2048 && image.getHeight() >= 1024, name);
            }
        }
        try (InputStream in = getClass().getResourceAsStream("/assets/spacemod/sky/NOTICE.md")) {
            assertNotNull(in);
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(text.contains("CC BY-SA 4.0") || text.contains("Attribution-ShareAlike 4.0"));
            assertTrue(text.contains("NASA Earth Observatory"));
            assertTrue(text.contains("NASA's Scientific Visualization Studio"));
        }
    }
}
