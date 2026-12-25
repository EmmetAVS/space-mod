package core13;

/** Double-double arithmetic, about 31 significant digits. */
record DD(double hi, double lo) {
    static final DD ZERO = new DD(0, 0);
    static final DD ONE = new DD(1, 0);
    static final DD TWO_PI = new DD(6.283185307179586, 2.4492935982947064e-16);

    static DD of(double x) {
        return new DD(x, 0);
    }

    /** Exact for every long. */
    static DD of(long x) {
        double hi = x;
        // (long) saturates at 2^63, so take that case apart.
        double lo = hi == 0x1p63 ? (double) (x - Long.MAX_VALUE) - 1 : (double) (x - (long) hi);
        return norm(hi, lo);
    }

    private static DD norm(double a, double b) {
        double s = a + b;
        return new DD(s, b - (s - a));
    }

    DD add(DD o) {
        double s = hi + o.hi;
        double bb = s - hi;
        double e = (hi - (s - bb)) + (o.hi - bb);
        double t = lo + o.lo;
        double bt = t - lo;
        double f = (lo - (t - bt)) + (o.lo - bt);
        e += t;
        double s2 = s + e;
        e = e - (s2 - s);
        e += f;
        return norm(s2, e);
    }

    DD add(double o) {
        return add(of(o));
    }

    DD neg() {
        return new DD(-hi, -lo);
    }

    DD sub(DD o) {
        return add(o.neg());
    }

    DD sub(double o) {
        return add(of(-o));
    }

    DD mul(DD o) {
        double p = hi * o.hi;
        double e = Math.fma(hi, o.hi, -p);
        e += hi * o.lo + lo * o.hi;
        return norm(p, e);
    }

    DD mul(double o) {
        double p = hi * o;
        double e = Math.fma(hi, o, -p) + lo * o;
        return norm(p, e);
    }

    DD sq() {
        return mul(this);
    }

    DD div(DD o) {
        double q1 = hi / o.hi;
        DD r = sub(o.mul(q1));
        double q2 = r.hi / o.hi;
        r = r.sub(o.mul(q2));
        double q3 = r.hi / o.hi;
        return norm(q1, q2).add(q3);
    }

    DD div(double o) {
        return div(of(o));
    }

    DD sqrt() {
        if (hi <= 0) {
            return ZERO;
        }
        double x = Math.sqrt(hi);
        DD r = sub(of(x).sq());
        return norm(x, r.hi / (2 * x));
    }

    DD abs() {
        return hi < 0 ? neg() : this;
    }

    double value() {
        return hi + lo;
    }
}
