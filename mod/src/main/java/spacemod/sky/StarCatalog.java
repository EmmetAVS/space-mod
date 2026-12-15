package spacemod.sky;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** The bundled star file ({@code sky/stars.csv}), as unit directions in astronomical axes. */
public final class StarCatalog {
    /** Obliquity of the ecliptic at J2000, in degrees (CORE-02 section 3, R6). */
    public static final double OBLIQUITY_DEGREES = 23.439291111;

    /** @param colourIndex B-V, or NaN if the catalogue has none */
    public record Star(int id, SkyVector direction, double magnitude, double colourIndex) {}

    /** Parses {@code id,ra_deg,dec_deg,mag,ci} rows after a header line. */
    public static List<Star> parse(Reader reader) {
        List<Star> stars = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(reader)) {
            String line = in.readLine(); // header
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] f = line.split(",", -1);
                stars.add(new Star(Integer.parseInt(f[0]),
                        fromEquatorial(Double.parseDouble(f[1]), Double.parseDouble(f[2])),
                        Double.parseDouble(f[3]),
                        f[4].isEmpty() ? Double.NaN : Double.parseDouble(f[4])));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return List.copyOf(stars);
    }

    /** J2000 equatorial right ascension and declination (degrees) to CORE-02's astronomical axes. */
    public static SkyVector fromEquatorial(double raDegrees, double decDegrees) {
        double ra = Math.toRadians(raDegrees);
        double dec = Math.toRadians(decDegrees);
        double x = Math.cos(dec) * Math.cos(ra);
        double y = Math.cos(dec) * Math.sin(ra);
        double z = Math.sin(dec);
        double eps = Math.toRadians(OBLIQUITY_DEGREES);
        // A turn about +X by the obliquity takes the equatorial pole to the ecliptic frame.
        return new SkyVector(x, y * Math.cos(eps) + z * Math.sin(eps),
                -y * Math.sin(eps) + z * Math.cos(eps));
    }

    private StarCatalog() {}
}
