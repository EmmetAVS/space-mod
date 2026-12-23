package core11;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * R3's two statements, on the doubles a path returns. A sample is used only where the spec's
 * conditions hold: every result successful and at least half the body's radius away.
 */
final class Smooth {
    private Smooth() {}

    /** Six numbers (position, velocity), or null where the path makes no claim. */
    interface Path {
        double[] at(long t);
    }

    static final class Family {
        final String name;
        double s1;
        double s2 = Double.NEGATIVE_INFINITY;
        long s1Count;
        long s2Count;
        long skipped;
        String s1Worst = "";
        String s2Worst = "";
        final C.Failures failures = new C.Failures();

        Family(String name) {
            this.name = name;
        }

        /** Fails on any violation, and on a family that measured nothing. */
        void check(boolean needS2) {
            C.report("ratios-" + name + ".txt", summary() + "\n");
            System.out.println(summary());
            failures.check(name);
            if (s1Count < 100 || needS2 && s2Count < 100) {
                throw new AssertionError(name + ": too few usable samples (suite or candidate defect): " + summary());
            }
        }

        String summary() {
            return String.format("%s: S1 max %.1f eps*|p| over %d; S2 max %.1f eps*|p| over %d; %d unusable%n"
                + "  S1 worst: %s%n  S2 worst: %s", name, s1, s1Count, s2Count == 0 ? 0 : s2, s2Count, skipped,
                s1Worst, s2Worst);
        }
    }

    private static final Map<String, Family> FAMILIES = new TreeMap<>();

    static synchronized Family family(String name) {
        return FAMILIES.computeIfAbsent(name, Family::new);
    }

    /** S1 from three consecutive samples. {@code scale} replaces |p(t)| when not NaN. */
    static void s1(Family f, double[] before, double[] at, double[] after, double minDistance,
            double scale, long t, java.util.function.Supplier<String> what) {
        if (before == null || at == null || after == null || C.radius(before) < minDistance
                || C.radius(at) < minDistance || C.radius(after) < minDistance) {
            f.skipped++;
            return;
        }
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double d = (after[i] - at[i]) - (at[i] - before[i]);
            sum += d * d;
        }
        double size = Double.isNaN(scale) ? C.radius(at) : scale;
        double ratio = Math.sqrt(sum) / (C.EPS * size);
        f.s1Count++;
        if (ratio > f.s1) {
            f.s1 = ratio;
            f.s1Worst = String.format("%.1f at t=%d %s", ratio, t, what.get());
        }
        if (!(ratio <= C.K)) {
            f.failures.add(String.format("S1 %.1f eps*|p| > 2048 at t=%d: %s; p(t-1)=%s p(t)=%s p(t+1)=%s",
                ratio, t, what.get(), Arrays.toString(before), Arrays.toString(at), Arrays.toString(after)));
        }
    }

    static void s1(Family f, Path p, long t, double minDistance, String what) {
        s1(f, p.at(t - 1), p.at(t), p.at(t + 1), minDistance, Double.NaN, t, () -> what);
    }

    /** S1 at every instant of [from, to], three results at a time. */
    static void scan(Family f, Path p, long from, long to, double minDistance, String what) {
        double[] before = p.at(from - 1);
        double[] at = p.at(from);
        for (long t = from; t <= to; t++) {
            double[] after = p.at(t + 1);
            s1(f, before, at, after, minDistance, Double.NaN, t, () -> what);
            before = at;
            at = after;
        }
    }

    /**
     * S2 for one pair. {@code distance} is m, the smallest distance from s to t; {@code thrust} is
     * the largest thrust acceleration between them.
     */
    static void s2(Family f, double[] ps, double[] pt, long s, long t, double distance, double mu,
            double thrust, double minDistance, java.util.function.Supplier<String> what) {
        if (ps == null || pt == null || !(distance >= minDistance)) {
            f.skipped++;
            return;
        }
        DD tau = DD.of(t).sub(DD.of(s)).div(1e6);
        DD sum = DD.ZERO;
        for (int i = 0; i < 3; i++) {
            DD d = DD.of(pt[i]).sub(ps[i]).sub(tau.mul(ps[i + 3]));
            sum = sum.add(d.sq());
        }
        double accel = mu / (distance * distance) + thrust;
        double seconds = tau.value();
        double excess = sum.sqrt().sub(DD.of(accel * seconds * seconds / 2)).value();
        double ratio = excess / (C.EPS * Math.max(C.radius(ps), C.radius(pt)));
        f.s2Count++;
        if (ratio > f.s2) {
            f.s2 = ratio;
            f.s2Worst = String.format("%.1f at s=%d t=%d %s", ratio, s, t, what.get());
        }
        if (!(ratio <= C.K)) {
            f.failures.add(String.format("S2 excess %.1f eps*|p| > 2048 at s=%d t=%d (m=%s, a=%s): %s; p(s),v(s)=%s p(t)=%s",
                ratio, s, t, distance, thrust, what.get(), Arrays.toString(ps), Arrays.toString(pt)));
        }
    }

    /**
     * m for a coast on one conic: the periapsis if the pair can straddle it, else the nearer end.
     */
    static double coastDistance(double[] ps, double[] pt, long s, long t, C.Elements el) {
        double near = Math.min(C.radius(ps), C.radius(pt));
        double[] early = s < t ? ps : pt;
        double[] late = s < t ? pt : ps;
        double span = Math.abs((double) t - (double) s) / 1e6;
        boolean inbound = early[0] * early[3] + early[1] * early[4] + early[2] * early[5] <= 0;
        boolean outbound = late[0] * late[3] + late[1] * late[4] + late[2] * late[5] >= 0;
        if (span >= 0.45 * el.period() || inbound && outbound) {
            return Math.min(near, el.periapsis());
        }
        return near;
    }

    /** A lower bound on the distance over a short pair, for paths that are not one conic. */
    static double shortDistance(double[] ps, double[] pt, long s, long t) {
        double speed = Math.max(C.norm(C.vel(ps)), C.norm(C.vel(pt)));
        return Math.min(C.radius(ps), C.radius(pt)) - 1.05 * speed * Math.abs((double) t - (double) s) / 1e6;
    }
}
