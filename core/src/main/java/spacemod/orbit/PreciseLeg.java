package spacemod.orbit;

import java.util.ArrayList;
import java.util.List;

/**
 * The end of a propagation in double-double arithmetic (an unevaluated sum of two doubles, about
 * 31 digits), for the rare spans whose rounding in double could exceed the accuracy target. It
 * starts from the anomaly found in double, so one or two Newton steps suffice.
 */
final class PreciseLeg {
    Vector3 position;
    Vector3 velocity;
    double chi;
    double radius;
    /** r·v/√μ at the end. */
    double sigma;

    private PreciseLeg() {}

    /** {@code dt - k * P} for the period P of the elliptic orbit through (r, v), in two parts. */
    static double[] withoutPeriods(Vector3 r, Vector3 v, double mu, double dt, double k) {
        DD m = DD.of(mu);
        DD alpha = alpha(r, v, m);
        DD period = DD.TWO_PI.over(m.times(alpha).sqrt().times(alpha));
        DD rest = period.times(DD.of(-k)).plus(DD.of(dt));
        return new double[] {rest.hi, rest.lo};
    }

    /** The state {@code dt[0] + dt[1]} seconds after (r, v), from an approximate anomaly. */
    static PreciseLeg solve(Vector3 r, Vector3 v, double mu, double[] dt, double guess) {
        DD m = DD.of(mu);
        DD sqrtMu = m.sqrt();
        DD r0 = dot(r, r).sqrt();
        DD alpha = alpha(r, v, m);
        DD sigma0 = dot(r, v).over(sqrtMu);
        DD target = sqrtMu.times(new DD(dt[0], dt[1]));
        DD chi = DD.of(guess);
        DD u0;
        DD u1;
        DD u2;
        DD radius;
        for (int steps = 1; ; steps++) {
            DD chi2 = chi.times(chi);
            DD[] c = stumpff(alpha.times(chi2));
            u0 = c[0];
            u1 = chi.times(c[1]);
            u2 = chi2.times(c[2]);
            DD u3 = chi2.times(chi).times(c[3]);
            radius = r0.times(u0).plus(sigma0.times(u1)).plus(u2);
            DD step = r0.times(u1).plus(sigma0.times(u2)).plus(u3).minus(target).over(radius);
            chi = chi.minus(step);
            double small = Math.abs(step.hi)
                    * Math.max(1.0 / Math.abs(chi.hi), Math.sqrt(Math.abs(alpha.hi)));
            if (!(small > 0x1p-44) || steps == 8) {
                // The functions at the new χ, to first order: Uₙ' = Uₙ₋₁ and U0' = −α·U1.
                DD v1 = u1.minus(step.times(u0));
                u2 = u2.minus(step.times(u1));
                u0 = u0.plus(step.times(alpha).times(u1));
                u1 = v1;
                radius = r0.times(u0).plus(sigma0.times(u1)).plus(u2);
                break;
            }
        }
        DD f = DD.of(1.0).minus(u2.over(r0));
        DD g = r0.times(u1).plus(sigma0.times(u2)).over(sqrtMu);
        DD fDot = DD.of(0.0).minus(sqrtMu.times(u1).over(radius.times(r0)));
        DD gDot = r0.times(u0).plus(sigma0.times(u1)).over(radius);
        PreciseLeg out = new PreciseLeg();
        out.position = combine(f, r, g, v);
        out.velocity = combine(fDot, r, gDot, v);
        out.chi = chi.hi;
        out.radius = radius.hi;
        out.sigma = sigma0.times(u0).plus(DD.of(1.0).minus(alpha.times(r0)).times(u1)).hi;
        return out;
    }

    private static Vector3 combine(DD a, Vector3 x, DD b, Vector3 y) {
        return new Vector3(a.times(DD.of(x.x())).plus(b.times(DD.of(y.x()))).hi,
                a.times(DD.of(x.y())).plus(b.times(DD.of(y.y()))).hi,
                a.times(DD.of(x.z())).plus(b.times(DD.of(y.z()))).hi);
    }

    private static DD alpha(Vector3 r, Vector3 v, DD mu) {
        return DD.of(2.0).over(dot(r, r).sqrt()).minus(dot(v, v).over(mu));
    }

    private static DD dot(Vector3 a, Vector3 b) {
        return DD.product(a.x(), b.x()).plus(DD.product(a.y(), b.y()))
                .plus(DD.product(a.z(), b.z()));
    }

    /** 1/2! … 1/27!, as far as the series for |z| ≤ 1/2 needs. */
    private static final List<DD> INVERSE_FACTORIAL = inverseFactorials();

    /** 1/i! at index i; a list that cannot be written (CORE-13 R4). */
    private static List<DD> inverseFactorials() {
        List<DD> table = new ArrayList<>();
        DD x = DD.of(1.0);
        table.add(x);
        for (int i = 1; i < 28; i++) {
            x = x.over(DD.of(i));
            table.add(x);
        }
        return List.copyOf(table);
    }

    /** c0…c3 of z: series at z/4ⁿ, then n quadruplings of the argument (half-angle formulas). */
    private static DD[] stumpff(DD z) {
        int n = 0;
        double scale = 1.0;
        while (Math.abs(z.hi) * scale > 0.5) {
            scale *= 0.25;
            n++;
        }
        DD x = new DD(z.hi * scale, z.lo * scale);
        DD minus = new DD(-x.hi, -x.lo);
        // Terms from 1/18! on are below 2^-53 of the sum, so doubles carry them.
        double t3 = 0.0;
        double t2 = 0.0;
        for (int i = INVERSE_FACTORIAL.size() - 1; i > 18; i -= 2) {
            t3 = Math.fma(t3, minus.hi, INVERSE_FACTORIAL.get(i).hi);
            t2 = Math.fma(t2, minus.hi, INVERSE_FACTORIAL.get(i - 1).hi);
        }
        DD c3 = DD.of(t3);
        DD c2 = DD.of(t2);
        for (int i = 17; i >= 3; i -= 2) {
            c3 = c3.times(minus).plus(INVERSE_FACTORIAL.get(i));
            c2 = c2.times(minus).plus(INVERSE_FACTORIAL.get(i - 1));
        }
        DD c1 = DD.of(1.0).minus(x.times(c3));
        DD c0 = DD.of(1.0).minus(x.times(c2));
        for (int i = 0; i < n; i++) {
            c3 = c2.plus(c0.times(c3)).scaled(0.25);
            c2 = c1.times(c1).scaled(0.5);
            c1 = c0.times(c1);
            c0 = c0.times(c0).scaled(2.0).minus(DD.of(1.0));
        }
        return new DD[] {c0, c1, c2, c3};
    }

    /** A double-double number. */
    private record DD(double hi, double lo) {
        static final DD TWO_PI = new DD(2.0 * Math.PI, 2.4492935982947064e-16);

        static DD of(double x) {
            return new DD(x, 0.0);
        }

        static DD product(double a, double b) {
            double p = a * b;
            return new DD(p, Math.fma(a, b, -p));
        }

        private static DD normal(double a, double b) {
            double s = a + b;
            return new DD(s, b - (s - a));
        }

        DD plus(DD o) {
            double s = hi + o.hi;
            double t = s - hi;
            double e = (hi - (s - t)) + (o.hi - t);
            double u = lo + o.lo;
            double w = u - lo;
            double g = (lo - (u - w)) + (o.lo - w);
            double p = s + (e + u);
            return normal(p, (e + u) - (p - s) + g);
        }

        DD minus(DD o) {
            return plus(new DD(-o.hi, -o.lo));
        }

        DD times(DD o) {
            double p = hi * o.hi;
            return normal(p, Math.fma(hi, o.hi, -p) + (hi * o.lo + lo * o.hi));
        }

        DD scaled(double powerOfTwo) {
            return new DD(hi * powerOfTwo, lo * powerOfTwo);
        }

        DD over(DD o) {
            double q = hi / o.hi;
            DD rest = minus(o.times(of(q)));
            double q2 = rest.hi / o.hi;
            rest = rest.minus(o.times(of(q2)));
            DD n = normal(q, q2);
            return normal(n.hi, n.lo + rest.hi / o.hi);
        }

        DD sqrt() {
            double s = Math.sqrt(hi);
            return normal(s, minus(product(s, s)).hi / (2.0 * s));
        }
    }
}
