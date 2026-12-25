package core13;

/**
 * Independent reference for two-body motion in double-double arithmetic: universal variables with
 * their own Stumpff functions. Checked against the 110-digit cases by {@link SelfCheckTest}.
 */
final class Ref {
    private Ref() {}

    /** Conic through a state: {@code e}, periapsis {@code q}, period (infinite unless elliptic). */
    record Conic(DD r0, DD sigma, DD alpha, DD q, double e, DD period) {}

    record State(DD[] r, DD[] v) {
        double[] doubles() {
            return new double[] {r[0].value(), r[1].value(), r[2].value(), v[0].value(), v[1].value(), v[2].value()};
        }

        DD radius() {
            return norm(r);
        }

        double radial() {
            return dot(r, v).hi();
        }
    }

    static DD[] dd(double[] a, int from) {
        return new DD[] {DD.of(a[from]), DD.of(a[from + 1]), DD.of(a[from + 2])};
    }

    static DD dot(DD[] a, DD[] b) {
        return a[0].mul(b[0]).add(a[1].mul(b[1])).add(a[2].mul(b[2]));
    }

    static DD norm(DD[] a) {
        return dot(a, a).sqrt();
    }

    static DD[] cross(DD[] a, DD[] b) {
        return new DD[] {a[1].mul(b[2]).sub(a[2].mul(b[1])), a[2].mul(b[0]).sub(a[0].mul(b[2])),
            a[0].mul(b[1]).sub(a[1].mul(b[0]))};
    }

    /** {@code s} is a state of six numbers. */
    static Conic conic(double[] s, double mu) {
        DD[] r = dd(s, 0);
        DD[] v = dd(s, 3);
        DD m = DD.of(mu);
        DD r0 = norm(r);
        DD sigma = dot(r, v).div(m.sqrt());
        DD alpha = DD.of(2).div(r0).sub(dot(v, v).div(m));
        DD ec = DD.ONE.sub(r0.mul(alpha));
        DD[] h = cross(r, v);
        DD p = dot(h, h).div(m);
        // The first form cancels far from periapsis, the second for a nearly circular orbit.
        DD e2 = ec.sq().hi() < 1 ? ec.sq().add(sigma.sq().mul(alpha)) : DD.ONE.sub(p.mul(alpha));
        DD e = e2.hi() <= 0 ? DD.ZERO : e2.sqrt();
        DD q = p.div(e.add(1));
        DD period = alpha.hi() > 0 ? DD.TWO_PI.div(m.sqrt().mul(alpha).mul(alpha.sqrt()))
            : DD.of(Double.POSITIVE_INFINITY);
        return new Conic(r0, sigma, alpha, q, e.value(), period);
    }

    /** Stumpff c0 to c3 at z. */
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

    /** sqrt(mu) t at universal anomaly chi, for the bracket. */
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

    static State propagate(double[] s, double mu, double dt) {
        return propagate(s, mu, DD.of(dt), conic(s, mu));
    }

    static State propagate(double[] s, double mu, DD t, Conic c) {
        DD[] r0 = dd(s, 0);
        DD[] v0 = dd(s, 3);
        DD sm = DD.of(mu).sqrt();
        double period = c.period.hi();
        if (Math.abs(t.hi()) > period) {
            // The number of revolutions stays below 2^53 in the supported range.
            t = t.sub(c.period.mul(Math.rint(t.hi() / period)));
        }
        if (t.hi() == 0) {
            return new State(r0, v0);
        }
        DD goal = sm.mul(t);
        double target = goal.value();
        double sign = Math.signum(target);
        double lo = 0;
        double hi = sign * Math.min(Math.abs(target) / c.r0.hi(), Math.sqrt(c.r0.hi()));
        for (int i = 0; i < 2000; i++) {
            double f = kepler(hi, c.r0.hi(), c.sigma.hi(), c.alpha.hi());
            if (!Double.isFinite(f) || sign * (f - target) >= 0) {
                break;
            }
            lo = hi;
            hi *= 2;
        }
        for (int i = 0; i < 60; i++) {
            double mid = 0.5 * (lo + hi);
            double f = kepler(mid, c.r0.hi(), c.sigma.hi(), c.alpha.hi());
            if (!Double.isFinite(f) || sign * (f - target) >= 0) {
                hi = mid;
            } else {
                lo = mid;
            }
        }
        DD chi = DD.of(0.5 * (lo + hi));
        DD curve = DD.ONE.sub(c.alpha.mul(c.r0));
        DD[] k = null;
        DD chi2 = null;
        DD z = null;
        for (int i = 0; i < 300; i++) {
            chi2 = chi.sq();
            z = c.alpha.mul(chi2);
            k = stumpff(z);
            DD f = c.sigma.mul(chi2).mul(k[2]).add(curve.mul(chi2).mul(chi).mul(k[3])).add(c.r0.mul(chi)).sub(goal);
            DD df = chi2.mul(k[2]).add(c.sigma.mul(chi).mul(k[1])).add(c.r0.mul(k[0]));
            DD step = f.div(df);
            if (!Double.isFinite(step.hi()) || i > 0 && Math.abs(step.hi()) <= Math.abs(chi.hi()) * 1e-31) {
                break;
            }
            chi = chi.sub(step);
            if (Math.abs(step.hi()) <= Math.abs(chi.hi()) * 1e-19) {
                // Quadratic convergence: this step was the last that matters.
                chi2 = chi.sq();
                z = c.alpha.mul(chi2);
                k = stumpff(z);
                break;
            }
        }
        DD f = DD.ONE.sub(chi2.mul(k[2]).div(c.r0));
        DD g = t.sub(chi2.mul(chi).mul(k[3]).div(sm));
        DD[] r = new DD[3];
        for (int i = 0; i < 3; i++) {
            r[i] = f.mul(r0[i]).add(g.mul(v0[i]));
        }
        DD rn = norm(r);
        DD fd = sm.div(rn.mul(c.r0)).mul(chi).mul(k[1]).neg();
        DD gd = DD.ONE.sub(chi2.mul(k[2]).div(rn));
        DD[] v = new DD[3];
        for (int i = 0; i < 3; i++) {
            v[i] = fd.mul(r0[i]).add(gd.mul(v0[i]));
        }
        return new State(r, v);
    }
}
