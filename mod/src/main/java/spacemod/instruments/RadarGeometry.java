package spacemod.instruments;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Where the radar puts things (UI-06 R5): a round plane for the craft's nose-right plane, seen from
 * above and behind, on the computer's 427×240 grid.
 */
public final class RadarGeometry {
    public static final double CENTRE_X = 102;
    public static final double CENTRE_Y = 128;
    public static final double RADIUS = 85;
    /** The middle, kept clear for the craft's symbol, as a share of the radius. */
    public static final double CLEAR = 0.34;
    private static final double TILT = Math.toRadians(47);
    /** The range that spaces distances logarithmically. */
    public static final double ALL = 0;
    private static final double[] STEPS = {100, 300, 1000, 3000, 10_000, 30_000, 100_000, ALL};

    public record Point(double x, double y, double depth) {}

    /**
     * @param foot where the line from the contact meets the plane
     * @param beyond farther than the range: drawn hollow at the edge
     */
    public record Blip(Point at, Point foot, boolean above, boolean beyond) {}

    /** A point of the craft's frame in units of the radius: right, up, ahead. */
    public static Point project(double right, double up, double ahead) {
        return new Point(CENTRE_X + right * RADIUS,
                CENTRE_Y - (up * Math.cos(TILT) + ahead * Math.sin(TILT)) * RADIUS,
                ahead * Math.cos(TILT) - up * Math.sin(TILT));
    }

    private static double raw(double distance, double range) {
        return range == ALL ? (Math.log10(Math.max(distance, 1e-9)) - 1) / 7 : distance / range;
    }

    /** From the centre, as a share of the radius. */
    public static double radius(double distance, double range) {
        return CLEAR + (1 - CLEAR) * Math.clamp(raw(distance, range), 0, 1);
    }

    public static Blip place(RelativeDirection to, double range) {
        double r = radius(to.distance(), range);
        return new Blip(project(to.right() * r, to.up() * r, to.ahead() * r),
                project(to.right() * r, 0, to.ahead() * r), to.up() >= 0, raw(to.distance(), range) > 1);
    }

    /** The next range outwards for a positive step, inwards for a negative one. */
    public static double step(double range, int steps) {
        int at = 0;
        while (at < STEPS.length - 1 && STEPS[at] != range) {
            at++;
        }
        return STEPS[Math.clamp(at + steps, 0, STEPS.length - 1)];
    }

    public static double[] rings(double range) {
        return range == ALL ? new double[] {100, 10_000, 1_000_000} : new double[] {range / 2};
    }

    public static String length(double metres) {
        if (metres < 1000) {
            return Math.round(metres) + " m";
        }
        String km = String.format(Locale.ROOT, "%,.1f", metres / 1000);
        return (km.endsWith(".0") ? km.substring(0, km.length() - 2) : km) + " km";
    }

    public static String scale(double range) {
        return range == ALL ? "ALL · log · rim 100,000 km" : length(range) + " · linear";
    }

    /** Contacts drawn at nearly one place, the most important first. */
    public static <T> List<List<T>> cluster(List<T> byImportance, java.util.function.Function<T, Point> where) {
        List<List<T>> clusters = new ArrayList<>();
        for (T item : byImportance) {
            Point at = where.apply(item);
            Optional<List<T>> host = clusters.stream().filter(cluster -> {
                Point there = where.apply(cluster.getFirst());
                return Math.hypot(there.x() - at.x(), there.y() - at.y()) < 5;
            }).findFirst();
            if (host.isPresent()) {
                host.get().add(item);
            } else {
                clusters.add(new ArrayList<>(List.of(item)));
            }
        }
        return clusters;
    }

    /** What a click on a cluster selects: the one after the selected, round and round. */
    public static <T> T next(List<T> cluster, T selected) {
        return cluster.get((cluster.indexOf(selected) + 1) % cluster.size());
    }

    /** A place for a cluster's numbers, clear of what is there already, or else the first. */
    public static MarkerLayout.Rect numbers(Point at, int width, int reach, List<MarkerLayout.Rect> taken) {
        double[][] offsets = {{reach, -5}, {-reach - width, -5}, {-width / 2.0, -reach - 8},
            {-width / 2.0, reach - 1}, {reach, -13}, {reach, 4}, {-reach - width, -13}, {-reach - width, 4},
            {reach + 8, -5}, {-reach - width - 8, -5}, {-width / 2.0, -reach - 17}, {-width / 2.0, reach + 8},
            {reach + 6, -21}, {reach + 6, 12}, {-reach - width - 6, -21}, {-reach - width - 6, 12}};
        MarkerLayout.Rect first = null;
        for (double[] offset : offsets) {
            double x = Math.round(at.x() + offset[0]);
            double y = Math.round(at.y() + offset[1]);
            MarkerLayout.Rect rect = new MarkerLayout.Rect(x, y, x + width, y + 9);
            if (first == null) {
                first = rect;
            }
            if (x >= 9 && rect.x1() <= 196 && y >= 37 && rect.y1() <= 217
                    && taken.stream().noneMatch(rect::overlaps)) {
                return rect;
            }
        }
        return first;
    }

    private RadarGeometry() {}
}
