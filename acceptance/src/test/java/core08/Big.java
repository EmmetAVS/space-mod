package core08;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * Binary floating point with 384 significant bits (115 decimal digits), truncated. An exponent that does not
 * fit its {@code int} is an {@link ArithmeticException}, never a wrong number.
 *
 * <p>A copy of CORE-14's class of the same name, so that the two suites can change apart.
 */
final class Big implements Comparable<Big> {
    static final int BITS = 384;
    static final Big ZERO = new Big(BigInteger.ZERO, 0);
    static final Big ONE = of(1.0);
    static final Big TWO = of(2.0);
    static final Big PI = of(new BigDecimal(
        "3.1415926535897932384626433832795028841971693993751058209749445923078164062862089986280348"
        + "253421170679821480865132823066470938446096"));
    static final Big TWO_PI = PI.shift(1);

    private final BigInteger m;
    private final int e;

    private Big(BigInteger m, int e) {
        this.m = m;
        this.e = e;
    }

    private static Big round(BigInteger m, int e) {
        int extra = m.bitLength() - BITS;
        return extra > 0 ? new Big(m.shiftRight(extra), Math.addExact(e, extra)) : new Big(m, e);
    }

    /** Exact. */
    static Big of(double x) {
        if (x == 0) {
            return ZERO;
        }
        if (!Double.isFinite(x)) {
            throw new ArithmeticException("not finite: " + x);
        }
        int k = Math.max(Math.getExponent(x), Double.MIN_EXPONENT) - 52;
        // Two steps: 2^-k alone may overflow.
        double scaled = Math.scalb(Math.scalb(x, -k / 2), -k - -k / 2);
        return new Big(BigInteger.valueOf((long) scaled), k);
    }

    /** Exact. */
    static Big of(long x) {
        return new Big(BigInteger.valueOf(x), 0);
    }

    static Big of(BigInteger x) {
        return round(x, 0);
    }

    static Big of(BigDecimal x) {
        BigDecimal scaled = x.multiply(new BigDecimal(BigInteger.ONE.shiftLeft(400)));
        return round(scaled.toBigInteger(), -400);
    }

    Big add(Big o) {
        if (m.signum() == 0) {
            return o;
        }
        if (o.m.signum() == 0) {
            return this;
        }
        Big a = e >= o.e ? this : o;
        Big b = e >= o.e ? o : this;
        long apart = (long) a.e - b.e;
        if (apart > 2 * BITS + 64) {    // too far apart to matter, unless a is short
            return a.m.bitLength() + apart > b.m.bitLength() + BITS + 8 ? a : b;
        }
        int gap = (int) apart;
        return round(a.m.shiftLeft(gap).add(b.m), b.e);
    }

    Big neg() {
        return new Big(m.negate(), e);
    }

    Big sub(Big o) {
        return add(o.neg());
    }

    Big mul(Big o) {
        return round(m.multiply(o.m), Math.addExact(e, o.e));
    }

    Big sq() {
        return mul(this);
    }

    Big mul(long o) {
        return round(m.multiply(BigInteger.valueOf(o)), e);
    }

    Big div(Big o) {
        int up = Math.max(0, BITS + 2 - m.bitLength() + o.m.bitLength());
        return round(m.shiftLeft(up).divide(o.m), Math.subtractExact(Math.subtractExact(e, o.e), up));
    }

    Big div(long o) {
        int up = Math.max(0, BITS + 66 - m.bitLength());
        return round(m.shiftLeft(up).divide(BigInteger.valueOf(o)), Math.subtractExact(e, up));
    }

    Big shift(int k) {
        return new Big(m, Math.addExact(e, k));
    }

    Big sqrt() {
        if (m.signum() < 0) {
            throw new ArithmeticException("square root of a negative number");
        }
        if (m.signum() == 0) {
            return ZERO;
        }
        int up = Math.max(0, 2 * BITS + 2 - m.bitLength());
        if (((e - up) & 1) != 0) {
            up++;
        }
        return round(m.shiftLeft(up).sqrt(), (e - up) / 2);
    }

    Big abs() {
        return m.signum() < 0 ? neg() : this;
    }

    int signum() {
        return m.signum();
    }

    @Override
    public int compareTo(Big o) {
        return sub(o).signum();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Big b && compareTo(b) == 0;
    }

    @Override
    public int hashCode() {
        return Double.hashCode(value());
    }

    Big max(Big o) {
        return compareTo(o) >= 0 ? this : o;
    }

    Big min(Big o) {
        return compareTo(o) <= 0 ? this : o;
    }

    /** The exponent of the leading bit, for comparing sizes. */
    int size() {
        return m.signum() == 0 ? Integer.MIN_VALUE : e + m.bitLength();
    }

    /** The nearest double, ties and subnormals included. */
    double value() {
        if (m.signum() == 0) {
            return 0;
        }
        if (size() > 1100) {
            return m.signum() * Double.POSITIVE_INFINITY;
        }
        if (size() < -1100) {
            return 0;
        }
        return decimal().doubleValue();
    }

    BigDecimal decimal() {
        return e >= 0 ? new BigDecimal(m.shiftLeft(e)) : new BigDecimal(m).divide(new BigDecimal(BigInteger.ONE.shiftLeft(-e)));
    }

    /** Fast, within a few ulp. */
    double near() {
        int extra = m.bitLength() - 62;
        double top = extra > 0 ? (double) m.shiftRight(extra).longValue() : (double) m.longValue();
        int k = extra > 0 ? e + extra : e;
        return Math.scalb(Math.scalb(top, k / 2), k - k / 2);
    }

    /** The nearest integer. */
    BigInteger rint() {
        Big h = add(of(0.5));
        return h.e >= 0 ? h.m.shiftLeft(h.e) : h.m.shiftRight(-h.e);
    }

    @Override
    public String toString() {
        return Double.toString(value());
    }

    // Functions

    /** sin and cos. */
    static Big[] sincos(Big x) {
        Big y = x.sub(TWO_PI.mul(of(x.div(TWO_PI).rint())));
        int k = 6;
        y = y.shift(-k);
        Big y2 = y.sq();
        Big s = y;
        Big c1 = ZERO;                  // cos - 1
        Big ts = y;
        Big tc = ONE;
        for (int n = 1; n < 80; n++) {
            tc = tc.mul(y2).div((2L * n - 1) * (2L * n)).neg();
            ts = ts.mul(y2).div((2L * n) * (2L * n + 1)).neg();
            c1 = c1.add(tc);
            s = s.add(ts);
            if (tc.size() < -BITS - 20) {
                break;
            }
        }
        for (int i = 0; i < k; i++) {   // on 1 - cos, which does not cancel
            Big s2 = s.mul(c1.add(ONE)).shift(1);
            c1 = s.sq().shift(1).neg();
            s = s2;
        }
        return new Big[] {s, c1.add(ONE)};
    }

    static Big exp(Big x) {
        int k = Math.max(0, x.size() + 8);
        Big y = x.shift(-k);
        Big t = ONE;
        Big s = ZERO;                   // exp - 1
        for (int n = 1; n < 200; n++) {
            t = t.mul(y).div(n);
            s = s.add(t);
            if (t.signum() == 0 || t.size() < -BITS - 20 - k) {
                break;
            }
        }
        for (int i = 0; i < k; i++) {
            s = s.add(TWO).mul(s);
        }
        return s.add(ONE);
    }

    /** ln, for a positive number. */
    static Big log(Big x) {
        Big scaled = x.shift(-x.size());
        Big y = of(Math.log(scaled.near()));
        for (int i = 0; i < 4; i++) {
            Big ex = exp(y);
            y = y.add(scaled.sub(ex).div(ex));
        }
        return y.add(LN2.mul(x.size()));
    }

    static final Big LN2 = of(new BigDecimal(
        "0.6931471805599453094172321214581765680755001343602552541206800094933936219696947156058633"
        + "2699641868754200148102057068573368552023576"));

    /** The angle of (x, y), from -pi to pi. */
    static Big atan2(Big y, Big x) {
        if (x.signum() == 0 && y.signum() == 0) {
            return ZERO;
        }
        Big n = x.sq().add(y.sq()).sqrt();
        Big c = x.div(n);
        Big s = y.div(n);
        Big a = of(Math.atan2(s.near(), c.near()));
        for (int i = 0; i < 4; i++) {
            Big[] sc = sincos(a);       // the sine of the difference, with the cubic term
            Big d = s.mul(sc[1]).sub(c.mul(sc[0]));
            a = a.add(d).add(d.sq().mul(d).div(6));
        }
        return a;
    }
}
