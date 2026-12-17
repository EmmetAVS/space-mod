package spacemod.sky;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import spacemod.sky.SkyScene.BodyView;

/** Fraction of the Sun's solid angle visible past foreground spheres. */
public final class SolarVisibility {
    private static final double TURN = 2 * Math.PI;
    private static final int RING_SAMPLES = 32;

    public static double visibleFraction(BodyView sun, List<BodyView> views) {
        double radius = sun.angularRadius();
        SkyVector axis = sun.direction();
        SkyVector reference = Math.abs(axis.y()) < 0.9 ? new SkyVector(0, 1, 0) : new SkyVector(1, 0, 0);
        SkyVector right = reference.cross(axis).normalized();
        SkyVector up = axis.cross(right);
        List<Blocker> blockers = new ArrayList<>();
        TreeSet<Double> boundaries = new TreeSet<>(List.of(0.0, radius));
        for (BodyView body : views) {
            if (body == sun) {
                continue;
            }
            SkyVector direction = body.direction();
            double gap = Math.atan2(axis.cross(direction).length(), axis.dot(direction));
            double size = body.angularRadius();
            if (gap >= radius + size) {
                continue;
            }
            // Compare on a common ray strictly inside the overlap. Disjoint solid spheres
            // cannot swap their order across the overlap.
            double ray = (Math.max(-radius, gap - size) + Math.min(radius, gap + size)) * 0.5;
            if (firstHit(body, gap - ray) >= firstHit(sun, ray)) {
                continue;
            }
            if (gap + radius <= size) {
                return 0;
            }
            blockers.add(new Blocker(gap, size, Math.atan2(direction.dot(up), direction.dot(right)) + Math.PI));
            boundaries.add(Math.min(radius, Math.abs(gap - size)));
            boundaries.add(Math.min(radius, gap + size));
        }
        if (blockers.isEmpty()) {
            return 1;
        }

        double area = 0;
        double start = 0;
        for (double end : boundaries.tailSet(0.0, false)) {
            double step = (end - start) / RING_SAMPLES;
            for (int i = 0; i < RING_SAMPLES; i++) {
                double ring = start + (i + 0.5) * step;
                area += visibleAzimuth(ring, blockers) * Math.sin(ring) * step;
            }
            start = end;
        }
        return Math.clamp(area / (2 * TURN * haversine(radius)), 0, 1);
    }

    private static double firstHit(BodyView body, double angle) {
        double sine = Math.sin(angle);
        double chord = Math.sqrt(Math.max(0, body.ratio() * body.ratio() - sine * sine));
        return body.distance() * (Math.cos(angle) - chord);
    }

    private static double visibleAzimuth(double ring, List<Blocker> blockers) {
        List<Interval> covered = new ArrayList<>(2 * blockers.size());
        for (Blocker blocker : blockers) {
            double gap = blocker.gap();
            double size = blocker.radius();
            if (gap + ring <= size) {
                return 0;
            }
            if (Math.abs(gap - ring) >= size) {
                continue;
            }
            // Half-angle form avoids subtracting two cosines near 1 for small bodies.
            double halfWidth = 2 * Math.asin(Math.sqrt(Math.clamp(
                    (haversine(size) - haversine(gap - ring)) / (Math.sin(gap) * Math.sin(ring)), 0, 1)));
            double left = blocker.azimuth() - halfWidth;
            double right = blocker.azimuth() + halfWidth;
            covered.add(new Interval(Math.max(0, left), Math.min(TURN, right)));
            if (left < 0) {
                covered.add(new Interval(TURN + left, TURN));
            } else if (right > TURN) {
                covered.add(new Interval(0, right - TURN));
            }
        }
        covered.sort(java.util.Comparator.comparingDouble(Interval::start));
        double width = TURN;
        double end = 0;
        for (Interval interval : covered) {
            width -= Math.max(0, interval.end() - Math.max(end, interval.start()));
            end = Math.max(end, interval.end());
        }
        return Math.max(0, width);
    }

    private static double haversine(double angle) {
        double sine = Math.sin(angle * 0.5);
        return sine * sine;
    }

    private record Blocker(double gap, double radius, double azimuth) {}
    private record Interval(double start, double end) {}

    private SolarVisibility() {}
}
