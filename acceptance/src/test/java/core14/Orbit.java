package core14;

/**
 * The exact motion of CORE-14: the two-body path through the doubles of a state, taken as exact
 * numbers, in 115-digit arithmetic. States come from universal variables, times of a given distance
 * from the classical anomalies. The generator in {@code acceptance/core14/reference} uses other
 * formulas and more digits; {@code ReferenceTest} compares the two.
 */
final class Orbit {
    private static final Big MILLION = Big.of(1_000_000L);

    final double[] s;
    final double mu;
    final Big bmu;
    final Big root;                 // sqrt(mu)
    private final Big[] r0v;
    private final Big[] v0v;
    final Big r0;
    final Big v0;
    final Big sigma;                // r.v / sqrt(mu)
    final Big alpha;                // 2/r - v^2/mu: 1/a, 0 for a parabola, negative for a hyperbola
    final Big p;                    // h^2 / mu
    final Big e;
    final Big q;                    // periapsis distance
    final boolean radial;           // r x v is exactly zero
    private final Big rootAlpha;    // sqrt |alpha|
    private final Big n;            // sqrt(mu) |alpha|^(3/2), per second
    final Big period;               // seconds; null unless closed
    private final Big sincePeriapsis;

    record State(Big[] r, Big[] v) {
        Big distance() {
            return norm(r);
        }

        double[] doubles() {
            return new double[] {r[0].value(), r[1].value(), r[2].value(), v[0].value(), v[1].value(), v[2].value()};
        }
    }

    /** {@code s} is x, y, z, vx, vy, vz: finite, with a position that is not zero; mu is positive. */
    Orbit(double[] s, double mu) {
        this.s = s;
        this.mu = mu;
        bmu = Big.of(mu);
        root = bmu.sqrt();
        r0v = new Big[] {Big.of(s[0]), Big.of(s[1]), Big.of(s[2])};
        v0v = new Big[] {Big.of(s[3]), Big.of(s[4]), Big.of(s[5])};
        r0 = norm(r0v);
        v0 = norm(v0v);
        sigma = dot(r0v, v0v).div(root);
        alpha = Big.TWO.div(r0).sub(dot(v0v, v0v).div(bmu));
        Big[] h = {r0v[1].mul(v0v[2]).sub(r0v[2].mul(v0v[1])), r0v[2].mul(v0v[0]).sub(r0v[0].mul(v0v[2])),
            r0v[0].mul(v0v[1]).sub(r0v[1].mul(v0v[0]))};
        // Products of doubles have 106 bits and are exact here, and so is the test for zero.
        radial = h[0].signum() == 0 && h[1].signum() == 0 && h[2].signum() == 0;
        p = dot(h, h).div(bmu);
        // e^2 as a sum of squares: (p/r - 1)^2 + sigma^2 p / r^2.
        Big c = p.div(r0).sub(Big.ONE);
        Big d = sigma.div(r0);
        e = c.sq().add(d.sq().mul(p)).sqrt();
        q = p.div(Big.ONE.add(e));
        rootAlpha = alpha.abs().sqrt();
        n = root.mul(alpha.abs()).mul(rootAlpha);
        period = alpha.signum() > 0 ? Big.TWO_PI.div(n) : null;
        sincePeriapsis = radial ? null : sincePeriapsis(r0, sigma);
    }

    static Big dot(Big[] a, Big[] b) {
        return a[0].mul(b[0]).add(a[1].mul(b[1])).add(a[2].mul(b[2]));
    }

    static Big norm(Big[] a) {
        return dot(a, a).sqrt();
    }

    static Big seconds(java.math.BigInteger micros) {
        return Big.of(micros).div(MILLION);
    }

    /** sqrt(r^3 / mu), seconds. */
    static double timeScale(double r, double mu) {
        return r * Math.sqrt(r / mu);
    }

    Big apoapsis() {
        return Big.ONE.add(e).div(alpha);
    }

    /** Seconds from the nearest periapsis passage to a point at distance r with r.v / sqrt(mu) = sig. */
    private Big sincePeriapsis(Big r, Big sig) {
        int sign = alpha.signum();
        if (sign == 0) {
            return q.mul(sig).add(sig.sq().mul(sig).div(6)).div(root);
        }
        Big sine = sig.mul(rootAlpha);                       // e sin E, or e sinh H
        Big cosine = Big.ONE.sub(alpha.mul(r));              // e cos E, or e cosh H
        if (sign > 0) {
            return Big.atan2(sine, cosine).sub(sine).div(n);
        }
        Big up = cosine.add(sine.abs()).div(e);
        Big h = Big.log(up);
        Big t = sine.abs().sub(h).div(n);
        return sig.signum() < 0 ? t.neg() : t;
    }

    /** Seconds from the anchor to a periapsis passage: the nearest one, or that plus k periods. */
    Big periapsis(long k) {
        Big t = sincePeriapsis.neg();
        return k == 0 ? t : t.add(period.mul(k));
    }

    /** Seconds from the anchor to the first passage at or after it ({@code sign} 1), or before; or null. */
    Big nextPeriapsis(int sign) {
        Big t = periapsis(0);
        if (t.signum() * sign >= 0) {
            return t;
        }
        return period == null ? null : t.add(period.mul(sign));
    }

    /** Seconds from the anchor to a state of this path, from the classical anomalies: not for closed orbits. */
    Big elapsed(State at) {
        return sincePeriapsis(at.distance(), dot(at.r, at.v).div(root)).sub(sincePeriapsis);
    }

    /** Seconds between a periapsis passage and distance {@code r}; null if the path does not reach it. */
    Big reach(Big r) {
        Big sq = r.shift(1).sub(alpha.mul(r).mul(r)).sub(p);
        return sq.signum() < 0 ? null : sincePeriapsis(r, sq.sqrt());
    }

    /**
     * Seconds from the anchor to the first instant, going forward ({@code sign} 1) or backward, at
     * which the path is closer to the centre than 10^-6 |r0|; null if it never is.
     */
    Big tooClose(int sign) {
        Big c = r0.mul(Big.of(1e-6));
        if (q.compareTo(c) >= 0) {
            return null;
        }
        Big t = nextPeriapsis(sign);
        return t == null ? null : t.sub(reach(c).mul(sign));
    }

    /** Stumpff functions c0 to c3 of z. */
    private static Big[] stumpff(Big z) {
        int k = Math.max(0, (z.size() + 7) / 2);
        Big y = z.shift(-2 * k);
        Big c2 = Big.ZERO;
        Big c3 = Big.ZERO;
        Big t2 = Big.of(0.5);
        Big t3 = Big.ONE.div(6);
        for (int i = 0; i < 80; i++) {
            c2 = c2.add(t2);
            c3 = c3.add(t3);
            t2 = t2.mul(y).div((2L * i + 3) * (2L * i + 4)).neg();
            t3 = t3.mul(y).div((2L * i + 4) * (2L * i + 5)).neg();
            if (t2.signum() == 0 || t2.size() < -Big.BITS - 16) {
                break;
            }
        }
        Big c0 = Big.ONE.sub(y.mul(c2));
        Big c1 = Big.ONE.sub(y.mul(c3));
        for (int i = 0; i < k; i++) {
            Big n0 = c0.sq().shift(1).sub(Big.ONE);
            Big n1 = c0.mul(c1);
            Big n2 = c1.sq().shift(-1);
            Big n3 = c2.add(c0.mul(c3)).shift(-2);
            c0 = n0;
            c1 = n1;
            c2 = n2;
            c3 = n3;
        }
        return new Big[] {c0, c1, c2, c3};
    }

    /** sqrt(mu) t at universal anomaly chi, in doubles, for the first guess. */
    private static double guess(double chi, double r0, double sigma, double alpha) {
        double z = alpha * chi * chi;
        double c2;
        double c3;
        if (Math.abs(z) < 0.1) {
            c2 = 0.5 - z / 24 + z * z / 720 - z * z * z / 40320 + z * z * z * z / 3628800;
            c3 = 1.0 / 6 - z / 120 + z * z / 5040 - z * z * z / 362880 + z * z * z * z / 39916800;
        } else if (z > 0) {
            double w = Math.sqrt(z);
            double h = Math.sin(w / 2);
            c2 = 2 * h * h / z;
            c3 = (w - Math.sin(w)) / (w * w * w);
        } else {
            double w = Math.sqrt(-z);
            double h = Math.sinh(w / 2);
            c2 = 2 * h * h / -z;
            c3 = (Math.sinh(w) - w) / (w * w * w);
        }
        return sigma * chi * chi * c2 + (1 - alpha * r0) * chi * chi * chi * c3 + r0 * chi;
    }

    /** sqrt(mu) t at universal anomaly chi. */
    private Big kepler(Big chi, Big sig, Big curve) {
        Big chi2 = chi.sq();
        Big[] k = stumpff(alpha.mul(chi2));
        return sig.mul(chi2).mul(k[2]).add(curve.mul(chi2).mul(chi).mul(k[3])).add(r0.mul(chi));
    }

    State at(long anchor, long t) {
        return at(java.math.BigInteger.valueOf(t).subtract(java.math.BigInteger.valueOf(anchor)));
    }

    State at(java.math.BigInteger micros) {
        return after(seconds(micros));
    }

    State after(Big t) {
        if (radial) {
            throw new IllegalStateException("radial");
        }
        if (period != null && t.abs().compareTo(period) > 0) {
            t = t.sub(period.mul(Big.of(t.div(period).rint())));
        }
        if (t.signum() == 0) {
            return new State(r0v, v0v);
        }
        int sign = t.signum();
        Big goal = root.mul(t).abs();
        Big sig = sign > 0 ? sigma : sigma.neg();             // solve forward in time
        Big curve = Big.ONE.sub(alpha.mul(r0));
        double g = goal.near();
        double dr = r0.near();
        double ds = sig.near();
        double da = alpha.near();
        double lo = 0;
        double hi = Math.min(g / dr, Math.sqrt(dr));
        for (int i = 0; i < 4000; i++) {
            double f = guess(hi, dr, ds, da);
            if (!(Double.isFinite(f) && f < g)) {
                break;
            }
            lo = hi;
            hi *= 2;
        }
        for (int i = 0; i < 60; i++) {
            double mid = 0.5 * (lo + hi);
            double f = guess(mid, dr, ds, da);
            if (Double.isFinite(f) && f < g) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        Big low = Big.ZERO;
        Big high = Big.of(hi).mul(4);           // of the refined end: the first one can be e^(10^9) too far
        // The guess is made in doubles, which a deep passage can defeat, so the bracket is checked here.
        for (int i = 0; kepler(high, sig, curve).compareTo(goal) < 0; i++) {
            if (i > 100) {
                throw new IllegalStateException("reference found no bracket");
            }
            low = high;
            high = high.shift(1);
        }
        Big chi = Big.of(0.5 * (lo + hi));
        Big[] k = null;
        Big chi2 = null;
        Big last = null;
        for (int i = 0; ; i++) {
            if (i > 2000) {
                throw new IllegalStateException("reference did not converge");
            }
            chi2 = chi.sq();
            k = stumpff(alpha.mul(chi2));
            Big f = sig.mul(chi2).mul(k[2]).add(curve.mul(chi2).mul(chi).mul(k[3])).add(r0.mul(chi)).sub(goal);
            Big df = chi2.mul(k[2]).add(sig.mul(chi).mul(k[1])).add(r0.mul(k[0]));
            if (f.signum() < 0) {
                low = chi;
            } else {
                high = chi;
            }
            Big step = f.div(df);
            if (step.signum() == 0 || step.size() < chi.size() - 200) {
                break;
            }
            // Newton while it stays in the bracket and its steps halve; otherwise the middle.
            Big next = chi.sub(step);
            if (next.compareTo(low) < 0 || next.compareTo(high) > 0
                || last != null && step.abs().shift(1).compareTo(last) > 0) {
                next = low.add(high).shift(-1);
            }
            last = next.sub(chi).abs();
            chi = next;
        }
        Big a = chi2.mul(k[2]);
        Big distance = a.add(sig.mul(chi).mul(k[1])).add(r0.mul(k[0]));
        Big f = Big.ONE.sub(a.div(r0));
        Big gt = t.abs().sub(chi2.mul(chi).mul(k[3]).div(root));
        Big fd = root.mul(chi).mul(k[1]).div(distance.mul(r0)).neg();
        Big gd = Big.ONE.sub(a.div(distance));
        Big[] r = new Big[3];
        Big[] v = new Big[3];
        for (int i = 0; i < 3; i++) {
            Big vi = sign > 0 ? v0v[i] : v0v[i].neg();
            r[i] = f.mul(r0v[i]).add(gt.mul(vi));
            Big w = fd.mul(r0v[i]).add(gd.mul(vi));
            v[i] = sign > 0 ? w : w.neg();
        }
        return new State(r, v);
    }

    static double error(Big[] exact, double[] got, int from) {
        Big sum = Big.ZERO;
        for (int i = 0; i < 3; i++) {
            sum = sum.add(exact[i].sub(Big.of(got[from + i])).sq());
        }
        return sum.sqrt().value();
    }

    /** R2's limits at a state of the exact motion. */
    double positionLimit(State at) {
        return 0.01 + 1e-14 * r0.max(at.distance()).value();
    }

    double velocityLimit(State at) {
        return 1e-5 + 1e-14 * v0.max(norm(at.v)).value();
    }

    /** R2 sets limits only where sqrt(|r|^3 / mu) is at least 100 s. */
    boolean limited(State at) {
        Big r = at.distance();
        return r.sq().mul(r).compareTo(bmu.mul(10_000)) >= 0;
    }

    /** 1 if the coast is supported, -1 if not, 0 if within a relative {@code margin} of a bound. */
    int supported(double margin) {
        if (radial) {
            return -1;
        }
        double scale = timeScale(r0.value(), mu);
        double[] inside = {mu / 1e-2, 2e20 / mu, r0.value() / 10, 1.5e13 / r0.value(), 10 / Math.max(e.value(), 1e-300),
            scale / 100};
        int result = 1;
        for (double x : inside) {
            if (x < 1 - margin) {
                return -1;
            }
            if (x < 1 + margin) {
                result = 0;
            }
        }
        return result;
    }
}
