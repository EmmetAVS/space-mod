package spacemod.orbit;

/**
 * Fast double-double reference for the exact two-body state and the kappa allowance of CORE-01.
 * Universal-variable form with a bracketed Newton solve in 31 digits; checked against the
 * 80-digit classical-anomaly reference of tools/reference (see README). Probe code.
 */
final class Ref {
    DD[] r = new DD[3];
    DD[] v = new DD[3];
    DD alpha;
    DD rm0;
    double period = Double.NaN;
    private double seed = Double.NaN;

    static Ref of(double mu, Vector3 r0, Vector3 v0, double dt, double seed) {
        Ref o = new Ref();
        DD[] r = {DD.of(r0.x()), DD.of(r0.y()), DD.of(r0.z())};
        DD[] v = {DD.of(v0.x()), DD.of(v0.y()), DD.of(v0.z())};
        DD rm = dot(r, r).sqrt();
        DD v2 = dot(v, v);
        DD sm = DD.of(mu).sqrt();
        DD al = DD.of(2).div(rm).sub(v2.div(DD.of(mu)));
        DD s0 = dot(r, v).div(sm);
        o.alpha = al;
        o.rm0 = rm;
        DD t = DD.of(dt);
        if (al.hi() > 0) {
            DD p = DD.PI.mul(2).div(sm.mul(al).mul(al.sqrt()));
            o.period = p.hi();
            t = t.sub(p.mul(Math.rint(dt / p.hi())));
        }
        DD target = sm.mul(t);
        // Bracket in double-double evaluations, then safeguarded Newton.
        double sgn = target.hi() < 0 ? -1 : 1;
        DD x;
        DD lo = DD.ZERO;
        DD hi = null;
        double g = Double.isNaN(seed) ? Math.abs(target.hi()) / rm.hi() : Math.abs(seed);
        if (al.hi() > 0) {
            g = Math.min(g, 2 * Math.PI / Math.sqrt(al.hi()));
        } else if (al.hi() < 0) {
            double sa = Math.sqrt(-al.hi());
            double m = Math.abs(target.hi()) * -al.hi() * sa;
            double h = Math.abs(s0.hi()) * sa;
            g = Math.min(g, (Math.log1p(2 * m) + 2 * Math.log1p(2 * h) + 3) / sa);
        }
        if (g == 0) {
            g = Double.MIN_NORMAL;
        }
        x = DD.of(g);
        for (int i = 0; i < 300; i++) {
            DD[] f = eval(rm, s0, al, target, x, sgn);
            if (f[0].hi() < 0) {
                lo = x;
            } else {
                hi = x;
            }
            DD n = x.sub(f[0].div(f[1]));
            if (Math.abs(n.sub(x).hi()) <= 1e-29 * x.hi()) {
                x = n;
                break;
            }
            if (n.sub(lo).hi() <= 0 || hi != null && n.sub(hi).hi() >= 0) {
                n = hi == null ? x.mul(2) : lo.hi() == 0 ? hi.mul(0.25) : lo.add(hi).mul(0.5);
            } else if (hi == null && n.hi() > 4 * x.hi()) {
                n = x.mul(4);
            }
            x = n;
        }
        DD[] f = eval(rm, s0, al, target, x, sgn);
        o.seed = x.hi();
        DD rr = f[1];
        DD u1 = f[2].mul(sgn);
        DD u2 = f[3];
        DD ff = DD.ONE.sub(u2.div(rm));
        DD gg = rm.mul(u1).add(s0.mul(u2)).div(sm);
        DD fd = sm.mul(u1).neg().div(rr.mul(rm));
        DD gd = rm.mul(f[4]).add(s0.mul(u1)).div(rr);
        for (int i = 0; i < 3; i++) {
            o.r[i] = r[i].mul(ff).add(v[i].mul(gg));
            o.v[i] = r[i].mul(fd).add(v[i].mul(gd));
        }
        return o;
    }

    /** {sgn*F, r, |u1|, u2, u0} at chi = sgn*x. */
    private static DD[] eval(DD rm, DD s0, DD al, DD target, DD x, double sgn) {
        DD x2 = x.mul(x);
        DD[] c = DD.stumpff(al.mul(x2));
        DD u1 = x.mul(c[1]);
        DD u2 = x2.mul(c[2]);
        DD u3 = x2.mul(x).mul(c[3]);
        DD s = s0.mul(sgn);
        return new DD[] {rm.mul(u1).add(s.mul(u2)).add(u3).sub(target.mul(sgn)),
            rm.mul(c[0]).add(s.mul(u1)).add(u2), u1, u2, c[0]};
    }

    static DD dot(DD[] a, DD[] b) {
        return a[0].mul(b[0]).add(a[1].mul(b[1])).add(a[2].mul(b[2]));
    }

    static double dist(DD[] a, DD[] b) {
        double s = 0;
        for (int i = 0; i < 3; i++) {
            double d = a[i].sub(b[i]).d();
            s += d * d;
        }
        return Math.sqrt(s);
    }

    static double dist(DD[] a, Vector3 b) {
        return dist(a, new DD[] {DD.of(b.x()), DD.of(b.y()), DD.of(b.z())});
    }

    static double norm(DD[] a) {
        return Math.sqrt(dot(a, a).hi());
    }

    /** {position error/limit, velocity error/limit, kappa_pos, kappa_vel, |r|, |v|}. */
    static double[] score(double mu, StateVector s, double dt, StateVector got) {
        return score(mu, s, dt, got, 0.3);
    }

    /** kappa is computed only when an error exceeds this share of the limit without it. */
    static double[] score(double mu, StateVector s, double dt, StateVector got, double from) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        Ref o = of(mu, r, v, dt, Double.NaN);
        double factor = Double.isNaN(o.period) ? 1
                : Math.max(1, Math.min(100, Math.abs(dt) / o.period));
        double rf = norm(o.r);
        double vf = norm(o.v);
        double lp = 0.01 * factor + 1e-14 * Math.max(r.norm(), rf);
        double lv = 1e-5 * factor + 1e-14 * Math.max(v.norm(), vf);
        double ep = dist(o.r, got.position());
        double ev = dist(o.v, got.velocity());
        double kp = 0;
        double kv = 0;
        if (ep > from * lp || ev > from * lv) { // kappa only matters for these
            double[] in = {mu, r.x(), r.y(), r.z(), v.x(), v.y(), v.z(), dt};
            for (int i = 0; i < 8; i++) {
                double[] q = in.clone();
                q[i] = Math.nextUp(q[i]);
                Ref w = of(q[0], new Vector3(q[1], q[2], q[3]), new Vector3(q[4], q[5], q[6]),
                        q[7], o.seed);
                kp = Math.max(kp, dist(o.r, w.r));
                kv = Math.max(kv, dist(o.v, w.v));
            }
        }
        return new double[] {ep / (lp + 8 * kp), ev / (lv + 8 * kv), kp, kv, rf, vf};
    }
}
