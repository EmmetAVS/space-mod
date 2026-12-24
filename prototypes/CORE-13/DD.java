package spacemod.orbit;

/** Double-double arithmetic (about 31 digits), for the reference in {@link Ref}. Probe code. */
record DD(double hi, double lo) {
    static final DD ZERO = new DD(0, 0);
    static final DD ONE = new DD(1, 0);
    static final DD PI = new DD(3.141592653589793, 1.2246467991473532e-16);
    static final DD LN2 = new DD(0.6931471805599453, 2.3190468138462996e-17);
    private static final DD[] INV_FACT = new DD[32];

    static {
        DD f = ONE;
        INV_FACT[0] = ONE;
        for (int i = 1; i < 32; i++) {
            f = f.div(of(i));
            INV_FACT[i] = f;
        }
    }

    static DD of(double x) {
        return new DD(x, 0);
    }

    static DD sum(double a, double b) {
        double s = a + b;
        double t = s - a;
        return new DD(s, (a - (s - t)) + (b - t));
    }

    private static DD quick(double a, double b) {
        double s = a + b;
        return new DD(s, b - (s - a));
    }

    static DD prod(double a, double b) {
        double p = a * b;
        return new DD(p, Math.fma(a, b, -p));
    }

    DD add(DD o) {
        DD s = sum(hi, o.hi);
        DD t = sum(lo, o.lo);
        DD u = quick(s.hi, s.lo + t.hi);
        return quick(u.hi, u.lo + t.lo);
    }

    DD neg() {
        return new DD(-hi, -lo);
    }

    DD sub(DD o) {
        return add(o.neg());
    }

    DD mul(DD o) {
        DD p = prod(hi, o.hi);
        return quick(p.hi, p.lo + (hi * o.lo + lo * o.hi));
    }

    DD mul(double x) {
        DD p = prod(hi, x);
        return quick(p.hi, p.lo + lo * x);
    }

    DD div(DD o) {
        double q1 = hi / o.hi;
        DD r = sub(o.mul(q1));
        double q2 = r.hi / o.hi;
        r = r.sub(o.mul(q2));
        double q3 = r.hi / o.hi;
        return quick(q1, q2).add(of(q3));
    }

    DD sqrt() {
        if (hi <= 0) {
            return ZERO;
        }
        double x = 1 / Math.sqrt(hi);
        double ax = hi * x;
        return sum(ax, sub(prod(ax, ax)).hi * (x * 0.5)).refineSqrt(this);
    }

    private DD refineSqrt(DD a) {
        DD r = a.sub(mul(this));
        return add(of(r.hi / (2 * hi)));
    }

    DD abs() {
        return hi < 0 ? neg() : this;
    }

    double d() {
        return hi + lo;
    }

    private DD scalb(int n) {
        return new DD(Math.scalb(hi, n), Math.scalb(lo, n));
    }

    DD exp() {
        int k = (int) Math.rint(hi / LN2.hi);
        DD r = sub(LN2.mul(k)).scalb(-6);
        DD s = ZERO;
        for (int i = 17; i >= 1; i--) {
            s = s.add(INV_FACT[i]).mul(r);
        }
        for (int i = 0; i < 6; i++) { // (1+s)^2 - 1 = 2s + s^2
            s = s.scalb(1).add(s.mul(s));
        }
        return s.add(ONE).scalb(k);
    }

    /** {sin, cos}. */
    DD[] sinCos() {
        double k = Math.rint(hi / (PI.hi / 2));
        DD r = sub(PI.scalb(-1).mul(k));
        DD r2 = r.mul(r).neg();
        DD s = ZERO;
        DD c = ZERO;
        for (int i = 14; i >= 1; i--) {
            s = s.add(INV_FACT[2 * i + 1]).mul(r2);
            c = c.add(INV_FACT[2 * i]).mul(r2);
        }
        s = s.add(ONE).mul(r);
        c = c.add(ONE);
        return switch ((int) (((long) k % 4 + 4) % 4)) {
            case 0 -> new DD[] {s, c};
            case 1 -> new DD[] {c, s.neg()};
            case 2 -> new DD[] {s.neg(), c.neg()};
            default -> new DD[] {c.neg(), s};
        };
    }

    /** {c0, c1, c2, c3} of the Stumpff argument z. */
    static DD[] stumpff(DD z) {
        if (Math.abs(z.hi) < 2) {
            DD c2 = ZERO;
            DD c3 = ZERO;
            DD m = z.neg();
            for (int i = 14; i >= 1; i--) {
                c2 = c2.add(INV_FACT[2 * i + 2]).mul(m);
                c3 = c3.add(INV_FACT[2 * i + 3]).mul(m);
            }
            c2 = c2.add(INV_FACT[2]);
            c3 = c3.add(INV_FACT[3]);
            return new DD[] {ONE.sub(z.mul(c2)), ONE.sub(z.mul(c3)), c2, c3};
        }
        DD c0;
        DD s1;
        DD s = z.abs().sqrt();
        if (z.hi > 0) {
            DD[] sc = s.sinCos();
            s1 = sc[0];
            c0 = sc[1];
        } else {
            DD e = s.exp();
            DD i = ONE.div(e);
            s1 = e.sub(i).scalb(-1);
            c0 = e.add(i).scalb(-1);
        }
        DD c1 = s1.div(s);
        return new DD[] {c0, c1, ONE.sub(c0).div(z), ONE.sub(c1).div(z)};
    }
}
