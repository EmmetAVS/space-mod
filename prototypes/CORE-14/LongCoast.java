package spacemod.orbit;

/**
 * CORE-14 prototype: the coast through one state, evaluated at any whole number of microseconds.
 * The orbit is worked out once in double-double arithmetic, relative to its periapsis. A query
 * takes whole periods out of the time since periapsis in double-double and solves the rest, at
 * most half a period, in double.
 */
public final class LongCoast {
    /** Near-radial limit, as SolverSettings.DEFAULT. */
    private static final double FRACTION = 1e-6;

    final StateVector anchor;
    final double rp;
    final double e;
    final double ra;
    final double alpha;
    final double sqrtMu;
    final double sqrtP;
    final Vector3 pHat;
    final Vector3 qHat;
    /** Time since periapsis at the start, and the period (null unless elliptic), s. */
    final DD start;
    final DD period;
    final double half;
    /** The coast exists for elapsed times strictly between these, s. */
    final DD enters;
    final DD left;
    final double speedP;

    public LongCoast(StateVector s, double mu) {
        anchor = s;
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        DD m = DD.of(mu);
        DD root = m.sqrt();
        DD r0 = dot(r, r).sqrt();
        DD al = DD.of(2).over(r0).minus(dot(v, v).over(m));
        DD[] h = {cross(r.y(), v.z(), r.z(), v.y()), cross(r.z(), v.x(), r.x(), v.z()),
                cross(r.x(), v.y(), r.y(), v.x())};
        DD h2 = h[0].times(h[0]).plus(h[1].times(h[1])).plus(h[2].times(h[2]));
        DD hn = h2.hi() > 0 ? h2.sqrt() : DD.of(0);
        DD p = h2.over(m);
        DD rootP = hn.over(root);
        DD sigma = dot(r, v).over(root);
        DD ec = p.over(r0).minus(DD.of(1));
        DD es = sigma.times(rootP).over(r0);
        DD e2 = ec.times(ec).plus(es.times(es));
        DD ecc = e2.hi() > 0 ? e2.sqrt() : DD.of(0);
        // Cosine and sine of the true anomaly at the start. Any direction serves for a circle.
        DD c = ecc.hi() > 0 ? ec.over(ecc) : DD.of(1);
        DD sn = ecc.hi() > 0 ? es.over(ecc) : DD.of(0);
        DD peri = p.over(ecc.plus(DD.of(1)));
        // s0 = h x r / (|h| |r|)
        DD[] rv = {DD.of(r.x()), DD.of(r.y()), DD.of(r.z())};
        DD hr = hn.times(r0);
        DD[] side = {h[1].times(rv[2]).minus(h[2].times(rv[1])),
                h[2].times(rv[0]).minus(h[0].times(rv[2])),
                h[0].times(rv[1]).minus(h[1].times(rv[0]))};
        double[] ph = new double[3];
        double[] qh = new double[3];
        for (int i = 0; i < 3; i++) {
            DD ri = rv[i].over(r0);
            // A straight fall or climb has no side: the motion never leaves pHat.
            DD si = hr.hi() > 0 ? side[i].over(hr) : DD.of(0);
            ph[i] = c.times(ri).minus(sn.times(si)).hi();
            qh[i] = sn.times(ri).plus(c.times(si)).hi();
        }
        pHat = new Vector3(ph[0], ph[1], ph[2]);
        qHat = new Vector3(qh[0], qh[1], qh[2]);
        // Universal functions at the start, measured from periapsis: U1 and U0 follow from the
        // true anomaly without dividing by the eccentricity.
        // Towards e = 1 divide by the eccentricity instead: the parameter may be zero.
        boolean round = ecc.hi() < 0.5;
        DD u1 = round ? r0.times(sn).over(rootP) : sigma.over(ecc);
        DD u0 = round ? ecc.plus(c).times(r0).over(p)
                : DD.of(1).minus(al.times(r0.minus(peri)).over(ecc));
        double guess;
        if (al.hi() > 0) {
            double sa = Math.sqrt(al.hi());
            guess = StrictMath.atan2(u1.hi() * sa, u0.hi()) / sa;
        } else if (al.hi() < 0) {
            double sa = Math.sqrt(-al.hi());
            guess = KeplerPropagator.asinh(u1.hi() * sa) / sa;
        } else {
            guess = u1.hi();
        }
        DD chi = DD.of(guess);
        DD[] u = null;
        for (int i = 0; i < 3; i++) {
            u = universal(al, chi);
            // U1 of the difference.
            DD d = u1.times(u[0]).minus(u0.times(u[1]));
            chi = chi.plus(d);
        }
        u = universal(al, chi);
        start = peri.times(u[1]).plus(u[3]).over(root);
        period = al.hi() > 0 ? DD.TWO_PI.over(root.times(al).times(al.sqrt())) : null;
        half = period == null ? Double.POSITIVE_INFINITY : 0.5 * period.hi();
        rp = peri.hi();
        e = ecc.hi();
        ra = al.hi() > 0 ? ecc.plus(DD.of(1)).over(al).hi() : Double.POSITIVE_INFINITY;
        alpha = al.hi();
        sqrtMu = root.hi();
        sqrtP = rootP.hi();
        speedP = hn.hi();
        double limit = FRACTION * r0.hi();
        DD in = null;
        DD out = null;
        if (rp < limit) {
            // Time from the limit to periapsis, from r = rp + e U2.
            DD tc = DD.of(timeAt((limit - rp) / e));
            DD zero = DD.of(0);
            if (start.hi() < 0) {
                in = zero.minus(tc).minus(start);
                out = period == null ? null : tc.minus(period).minus(start);
            } else {
                in = period == null ? null : period.minus(tc).minus(start);
                out = tc.minus(start);
            }
        }
        enters = in;
        left = out;
    }

    /** The time from periapsis to where U2 has the given value, s. */
    private double timeAt(double u2) {
        double chi;
        if (alpha > 0) {
            chi = 2 * StrictMath.asin(Math.min(1, Math.sqrt(alpha * u2 / 2))) / Math.sqrt(alpha);
        } else if (alpha < 0) {
            chi = 2 * KeplerPropagator.asinh(Math.sqrt(-alpha * u2 / 2)) / Math.sqrt(-alpha);
        } else {
            chi = Math.sqrt(2 * u2);
        }
        StumpffFunctions f = new StumpffFunctions();
        f.evaluate(alpha * chi * chi);
        return (rp * chi * f.c1 + chi * chi * chi * f.c3) / sqrtMu;
    }

    /** U0 to U3 in double-double. */
    private static DD[] universal(DD al, DD chi) {
        DD x2 = chi.times(chi);
        DD[] c = DD.stumpff(al.times(x2));
        return new DD[] {c[0], chi.times(c[1]), x2.times(c[2]), x2.times(chi).times(c[3])};
    }

    /** Null where the span comes nearer the centre than the near-radial limit. */
    public StateVector at(long micros) {
        // Both halves are exact doubles. (double) micros is not, and casting it back saturates
        // near Long.MAX_VALUE.
        long high = micros >> 32 << 32;
        DD t = DD.of(high).plus(DD.of(micros - high)).over(DD.of(1e6));
        if (enters != null && t.minus(enters).hi() >= 0 || left != null && t.minus(left).hi() <= 0) {
            return null;
        }
        if (micros == 0) {
            return anchor;
        }
        DD tau = t.plus(start);
        if (period != null && Math.abs(tau.hi()) > half) {
            tau = tau.minus(period.times(DD.of(Math.rint(tau.hi() / period.hi()))));
            if (Math.abs(tau.hi()) > half) {
                tau = tau.minus(period.times(DD.of(Math.rint(tau.hi() / period.hi()))));
            }
        }
        return fromPeriapsis(tau.hi());
    }

    private static DD seconds(long micros) {
        long high = micros >> 32 << 32;
        return DD.of(high).plus(DD.of(micros - high)).over(DD.of(1e6));
    }

    public double periapsis() {
        return rp;
    }

    public double apoapsis() {
        return ra;
    }

    public boolean elliptic() {
        return period != null;
    }

    /** Whether a periapsis passage lies between two instants, or within 1 us of either. */
    public boolean passesPeriapsis(long a, long b) {
        DD x = seconds(a).plus(start).minus(DD.of(1e-6));
        DD y = seconds(b).plus(start).plus(DD.of(1e-6));
        if (period == null) {
            return x.hi() <= 0 && y.hi() >= 0;
        }
        return Math.floor(x.over(period).hi()) != Math.floor(y.over(period).hi());
    }

    /** First index of an apsis (even periapsis, odd apoapsis) at or after an instant. */
    public long apsisIndex(long micros) {
        return (long) Math.ceil(seconds(micros).plus(start).over(period).times(DD.of(2)).hi() - 1e-6);
    }

    /** The instant of apsis i, us from the start. */
    public long apsis(long i) {
        DD x = period.times(DD.of(0.5 * i)).minus(start).times(DD.of(1e6));
        return (long) Math.rint(x.hi()) + Math.round(x.lo() + (x.hi() - Math.rint(x.hi())));
    }

    static final ThreadLocal<long[]> STEPS = ThreadLocal.withInitial(() -> new long[2]);

    /** The state tau seconds after periapsis (|tau| at most half a period). */
    StateVector fromPeriapsis(double tau) {
        double target = sqrtMu * Math.abs(tau);
        StumpffFunctions c = new StumpffFunctions();
        // rp U1 + U3 = target, with chi >= 0. The left side is increasing and, up to half a
        // period, convex or nearly so; keep a bracket in case a step leaves it.
        double lo = 0;
        double hi = alpha > 0 ? 1.0000001 * Math.PI / Math.sqrt(alpha) : Double.POSITIVE_INFINITY;
        double chi = guess(target);
        if (!(chi < hi)) {
            chi = hi;
        }
        double u0 = 1, u1 = 0, u2 = 0, u3 = 0, r = rp;
        if (target > 0) {
            for (int i = 0; ; i++) {
                double x2 = chi * chi;
                double x2Err = Math.fma(chi, chi, -x2);
                double z = alpha * x2;
                c.evaluate(z, Math.fma(alpha, x2, -z) + alpha * x2Err);
                u0 = c.c0;
                u1 = chi * c.c1;
                u2 = x2 * c.c2;
                u3 = x2 * chi * c.c3;
                r = Math.fma(e, u2, rp);
                double f = Math.fma(rp, u1, u3) - target;
                double step;
                if (Double.isNaN(f)) {
                    hi = chi;
                    step = Double.NaN;
                } else {
                    if (f > 0) {
                        hi = Math.min(hi, chi);
                    } else {
                        lo = Math.max(lo, chi);
                    }
                    double f2 = e * u1;
                    double root = Math.sqrt(Math.abs(16 * r * r - 20 * f * f2));
                    step = 5 * f / (r + root);
                }
                if (Math.abs(step) <= 1e-9 * chi || i == 60) {
                    // The rest to second order: exact to rounding.
                    double d = -f / r;
                    d -= 0.5 * e * u1 / r * d * d;
                    double n1 = u1 + d * u0 - 0.5 * d * d * alpha * u1;
                    double n2 = u2 + d * u1 + 0.5 * d * d * u0;
                    u0 = u0 - d * alpha * u1 - 0.5 * d * d * alpha * u0;
                    u1 = n1;
                    u2 = n2;
                    r = Math.fma(e, u2, rp);
                    STEPS.get()[0] += i + 1;
                    STEPS.get()[1]++;
                    break;
                }
                double next = chi - step;
                if (!(next > lo && next < hi)) {
                    next = Double.isInfinite(hi) ? 2 * chi : 0.5 * (lo + hi);
                }
                chi = next;
            }
        }
        double s = tau < 0 ? -1 : 1;
        double x = rp - u2;
        double y = s * sqrtP * u1;
        double vx = -s * sqrtMu * u1 / r;
        double vy = speedP * u0 / r;
        return new StateVector(sum(x, pHat, y, qHat), sum(vx, pHat, vy, qHat));
    }

    private double guess(double target) {
        // Parabola with this periapsis: rp x + x^3/6 = target.
        double w = Math.cbrt(3 * target + Math.sqrt(9 * target * target + 8 * rp * rp * rp));
        double parabola = w - 2 * rp / w;
        if (alpha > 0) {
            double sa = Math.sqrt(alpha);
            double mean = target * alpha * sa;
            // Elliptic: a common starter in the eccentric anomaly.
            double ea = mean + 0.85 * e;
            return Math.min(e > 0.8 && mean < 1 ? parabola * 1.02 : ea / sa, Math.PI / sa);
        }
        if (alpha < 0) {
            double sa = Math.sqrt(-alpha);
            double mean = target * -alpha * sa;
            return Math.min(parabola, StrictMath.log(2 * mean / e + 1.8) / sa);
        }
        return parabola;
    }

    private static Vector3 sum(double a, Vector3 x, double b, Vector3 y) {
        return new Vector3(Math.fma(a, x.x(), b * y.x()), Math.fma(a, x.y(), b * y.y()),
                Math.fma(a, x.z(), b * y.z()));
    }

    private static DD cross(double a, double b, double c, double d) {
        return DD.product(a, b).minus(DD.product(c, d));
    }

    private static DD dot(Vector3 a, Vector3 b) {
        return DD.product(a.x(), b.x()).plus(DD.product(a.y(), b.y())).plus(DD.product(a.z(), b.z()));
    }
}
