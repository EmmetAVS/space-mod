package core11;

/**
 * Independent reference for two-body motion: universal variables in double-double arithmetic,
 * with its own Stumpff functions. It shares nothing with the engine.
 */
final class Ref {
    private Ref() {}

    record State(DD[] r, DD[] v) {
        double[] doubles() {
            return new double[] {r[0].value(), r[1].value(), r[2].value(),
                v[0].value(), v[1].value(), v[2].value()};
        }

        double radius() {
            return dot(r, r).sqrt().value();
        }
    }

    /** Duration of {@code micros} microseconds in seconds. */
    static DD seconds(long micros) {
        return DD.of(micros).div(1e6);
    }

    static State at(double[] r0, double[] v0, double mu, long micros) {
        return propagate(r0, v0, mu, seconds(micros));
    }

    static State at(double[] r0, double[] v0, double mu, double seconds) {
        return propagate(r0, v0, mu, DD.of(seconds));
    }

    private static DD[] dd(double[] a) {
        return new DD[] {DD.of(a[0]), DD.of(a[1]), DD.of(a[2])};
    }

    static DD dot(DD[] a, DD[] b) {
        return a[0].mul(b[0]).add(a[1].mul(b[1])).add(a[2].mul(b[2]));
    }

    /** Stumpff c0..c3 at z. */
    private static DD[] stumpff(DD z) {
        int k = 0;
        while (Math.abs(z.hi()) > 0.1 && k < 600) {
            z = z.mul(0.25);
            k++;
        }
        DD c2 = DD.ZERO;
        DD c3 = DD.ZERO;
        DD t2 = DD.of(0.5);
        DD t3 = DD.ONE.div(6);
        for (int n = 0; n < 14; n++) {
            c2 = c2.add(t2);
            c3 = c3.add(t3);
            t2 = t2.mul(z).neg().div((2.0 * n + 3) * (2.0 * n + 4));
            t3 = t3.mul(z).neg().div((2.0 * n + 4) * (2.0 * n + 5));
        }
        DD c0 = DD.ONE.sub(z.mul(c2));
        DD c1 = DD.ONE.sub(z.mul(c3));
        for (int i = 0; i < k; i++) {
            DD n0 = c0.sq().mul(2).sub(1);
            DD n1 = c0.mul(c1);
            DD n2 = c1.sq().mul(0.5);
            DD n3 = c2.add(c0.mul(c3)).mul(0.25);
            c0 = n0;
            c1 = n1;
            c2 = n2;
            c3 = n3;
        }
        return new DD[] {c0, c1, c2, c3};
    }

    /** sqrt(mu) * t(chi) for the double-precision bracket. */
    private static double kepler(double chi, double r0, double sigma, double alpha) {
        double z = alpha * chi * chi;
        double c2;
        double c3;
        if (Math.abs(z) < 0.1) {
            c2 = 0.5 - z / 24 + z * z / 720 - z * z * z / 40320 + z * z * z * z / 3628800;
            c3 = 1.0 / 6 - z / 120 + z * z / 5040 - z * z * z / 362880 + z * z * z * z / 39916800;
        } else if (z > 0) {
            double s = Math.sqrt(z);
            double h = Math.sin(s / 2);
            c2 = 2 * h * h / z;
            c3 = (s - Math.sin(s)) / (s * s * s);
        } else {
            double s = Math.sqrt(-z);
            double h = Math.sinh(s / 2);
            c2 = 2 * h * h / -z;
            c3 = (Math.sinh(s) - s) / (s * s * s);
        }
        return sigma * chi * chi * c2 + (1 - alpha * r0) * chi * chi * chi * c3 + r0 * chi;
    }

    static State propagate(double[] r0a, double[] v0a, double mu, DD dt) {
        DD[] r0 = dd(r0a);
        DD[] v0 = dd(v0a);
        if (dt.hi() == 0) {
            return new State(r0, v0);
        }
        DD r0n = dot(r0, r0).sqrt();
        DD sm = DD.of(mu).sqrt();
        DD sigma = dot(r0, v0).div(sm);
        DD alpha = DD.of(2).div(r0n).sub(dot(v0, v0).div(DD.of(mu)));
        DD t = dt;
        if (alpha.hi() > 0) {
            DD period = DD.TWO_PI.div(sm.mul(alpha).mul(alpha.sqrt()));
            if (Math.abs(t.hi()) > period.hi()) {
                double n = Math.rint(t.hi() / period.hi());
                t = t.sub(period.mul(n));
            }
        }
        if (t.hi() == 0) {
            return new State(r0, v0);
        }
        double target = sm.mul(t).value();
        double sign = Math.signum(target);
        double lo = 0;
        double hi = sign * Math.max(1e-30, Math.min(Math.abs(target) / r0n.hi(), 1.0));
        for (int i = 0; i < 2000; i++) {
            double f = kepler(hi, r0n.hi(), sigma.hi(), alpha.hi());
            if (!Double.isFinite(f) || sign * (f - target) >= 0) {
                break;
            }
            lo = hi;
            hi *= 2;
        }
        for (int i = 0; i < 200; i++) {
            double mid = 0.5 * (lo + hi);
            if (mid == lo || mid == hi) {
                break;
            }
            double f = kepler(mid, r0n.hi(), sigma.hi(), alpha.hi());
            if (!Double.isFinite(f) || sign * (f - target) >= 0) {
                hi = mid;
            } else {
                lo = mid;
            }
        }
        DD chi = DD.of(0.5 * (lo + hi));
        DD goal = sm.mul(t);
        DD oneMinus = DD.ONE.sub(alpha.mul(r0n));
        DD[] c = null;
        DD chi2 = null;
        for (int i = 0; i < 8; i++) {
            chi2 = chi.sq();
            c = stumpff(alpha.mul(chi2));
            DD f = sigma.mul(chi2).mul(c[2]).add(oneMinus.mul(chi2).mul(chi).mul(c[3])).add(r0n.mul(chi)).sub(goal);
            DD z = alpha.mul(chi2);
            DD df = chi2.mul(c[2]).add(sigma.mul(chi).mul(DD.ONE.sub(z.mul(c[3])))).add(r0n.mul(DD.ONE.sub(z.mul(c[2]))));
            DD step = f.div(df);
            chi = chi.sub(step);
            if (Math.abs(step.hi()) <= Math.abs(chi.hi()) * 1e-28) {
                break;
            }
        }
        chi2 = chi.sq();
        DD z = alpha.mul(chi2);
        c = stumpff(z);
        DD f = DD.ONE.sub(chi2.mul(c[2]).div(r0n));
        DD g = t.sub(chi2.mul(chi).mul(c[3]).div(sm));
        DD[] r = new DD[3];
        for (int i = 0; i < 3; i++) {
            r[i] = f.mul(r0[i]).add(g.mul(v0[i]));
        }
        DD rn = dot(r, r).sqrt();
        DD fd = sm.div(rn.mul(r0n)).mul(chi).mul(z.mul(c[3]).sub(1));
        DD gd = DD.ONE.sub(chi2.mul(c[2]).div(rn));
        DD[] v = new DD[3];
        for (int i = 0; i < 3; i++) {
            v[i] = fd.mul(r0[i]).add(gd.mul(v0[i]));
        }
        return new State(r, v);
    }
}
