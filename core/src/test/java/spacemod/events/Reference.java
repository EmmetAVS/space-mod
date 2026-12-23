package spacemod.events;

import java.util.ArrayList;
import java.util.List;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** The definition of R4, built from the public API only, and brute-force searches over it. */
final class Reference {
    private Reference() {}

    /** {@code d(t)} of R4, or NaN if a state is missing. */
    static double distance(BodyCatalog catalog, Trajectory a, Trajectory b, long t) {
        if (!(a.at(t) instanceof TrajectoryResult.Success sa)
                || !(b.at(t) instanceof TrajectoryResult.Success sb)) {
            return Double.NaN;
        }
        BodyTree tree = BodyTree.of(catalog);
        String common = nearestCommonAncestor(catalog, sa.state().body(), sb.state().body());
        AstroState pa = BodyFrames.convert(tree, sa.state(), common);
        AstroState pb = BodyFrames.convert(tree, sb.state(), common);
        return pa.state().position().minus(pb.state().position()).norm();
    }

    static String nearestCommonAncestor(BodyCatalog catalog, String x, String y) {
        List<String> chainY = new ArrayList<>();
        for (String c = y; c != null; c = catalog.body(c).parentId()) {
            chainY.add(c);
        }
        for (String c = x; c != null; c = catalog.body(c).parentId()) {
            if (chainY.contains(c)) {
                return c;
            }
        }
        throw new IllegalArgumentException("no common ancestor");
    }

    /** Every instant in {@code (from, to]} at which the side of {@code d <= threshold} changes. */
    static List<Long> everyMicrosecond(BodyCatalog catalog, Trajectory a, Trajectory b,
            double threshold, long from, long to) {
        List<Long> out = new ArrayList<>();
        boolean inside = distance(catalog, a, b, from) <= threshold;
        for (long t = from + 1; t <= to; t++) {
            boolean now = distance(catalog, a, b, t) <= threshold;
            if (now != inside) {
                out.add(t);
            }
            inside = now;
        }
        return out;
    }

    /**
     * Checks a result against evaluating {@code d} directly: every microsecond in a window around
     * each reported instant, and at a coarse step elsewhere, where the number of reported instants
     * between two samples must have the parity of the change of side between them.
     */
    static void checkAgainstEvaluation(BodyCatalog catalog, Trajectory a, Trajectory b,
            double threshold, long from, long to, EventSearch.Crossings result, long window,
            long coarse) {
        org.junit.jupiter.api.Assertions.assertEquals(
                distance(catalog, a, b, from) <= threshold, result.insideAtStart());
        long through = result.completeThrough();
        for (long instant : result.instants()) {
            long lo = Math.max(from, instant - window);
            long hi = Math.min(through, instant + window);
            List<Long> expected = everyMicrosecond(catalog, a, b, threshold, lo, hi);
            List<Long> reported = result.instants().stream()
                    .filter(t -> t > lo && t <= hi).toList();
            org.junit.jupiter.api.Assertions.assertEquals(expected, reported,
                    "window around " + instant);
        }
        boolean side = result.insideAtStart();
        int sinceLast = 0;
        int index = 0;
        List<Long> instants = result.instants();
        long previous = from;
        for (long t = from + coarse; ; t += coarse) {
            long at = Math.min(t, through);
            if (at <= previous) {
                break;
            }
            int count = 0;
            while (index < instants.size() && instants.get(index) <= at) {
                count++;
                index++;
            }
            boolean now = distance(catalog, a, b, at) <= threshold;
            org.junit.jupiter.api.Assertions.assertEquals(now != side, count % 2 == 1,
                    "parity of changes of side up to " + at);
            side = now;
            previous = at;
            sinceLast += count;
            if (at == through) {
                break;
            }
        }
        org.junit.jupiter.api.Assertions.assertEquals(instants.size(), sinceLast);
    }
}
