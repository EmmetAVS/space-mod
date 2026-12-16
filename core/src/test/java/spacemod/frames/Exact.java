package spacemod.frames;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import spacemod.orbit.Vector3;

/**
 * High-precision reference arithmetic for the accuracy sweeps: the CORE-02 formulas in
 * {@link BigDecimal}, with sine and cosine by Taylor series.
 */
final class Exact {

    private Exact() {}

    static final MathContext MC = new MathContext(110);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal PI = BigDecimal.valueOf(16).multiply(atanOfInverse(5))
            .subtract(BigDecimal.valueOf(4).multiply(atanOfInverse(239)));
    private static final BigDecimal TWO_PI = PI.multiply(TWO);
    private static final BigDecimal SMALLEST = BigDecimal.ONE.movePointLeft(115);

    static BigDecimal of(double x) {
        return new BigDecimal(x);
    }

    /** Microseconds as seconds. */
    static BigDecimal seconds(long micros) {
        return BigDecimal.valueOf(micros, 6);
    }

    private static BigDecimal atanOfInverse(int n) {
        BigDecimal square = BigDecimal.valueOf((long) n * n);
        BigDecimal power = BigDecimal.ONE.divide(BigDecimal.valueOf(n), MC);
        BigDecimal sum = power;
        for (int k = 1;; k++) {
            power = power.divide(square, MC);
            BigDecimal term = power.divide(BigDecimal.valueOf(2L * k + 1), MC);
            if (term.compareTo(BigDecimal.ONE.movePointLeft(115)) < 0) {
                return sum;
            }
            sum = k % 2 == 1 ? sum.subtract(term, MC) : sum.add(term, MC);
        }
    }

    /** {cos x, sin x}. */
    static BigDecimal[] cosSin(BigDecimal x) {
        BigDecimal turns = x.divide(TWO_PI, MC).setScale(0, RoundingMode.HALF_EVEN);
        BigDecimal reduced = x.subtract(turns.multiply(TWO_PI), MC);
        BigDecimal cos = BigDecimal.ZERO;
        BigDecimal sin = BigDecimal.ZERO;
        BigDecimal term = BigDecimal.ONE;
        for (int n = 0; n < 8 || term.abs().compareTo(SMALLEST) > 0; n++) {
            BigDecimal signed = (n / 2) % 2 == 0 ? term : term.negate();
            if (n % 2 == 0) {
                cos = cos.add(signed, MC);
            } else {
                sin = sin.add(signed, MC);
            }
            term = term.multiply(reduced, MC).divide(BigDecimal.valueOf(n + 1L), MC);
        }
        return new BigDecimal[] {cos, sin};
    }

    record V(BigDecimal x, BigDecimal y, BigDecimal z) {
        static V of(Vector3 v) {
            return new V(Exact.of(v.x()), Exact.of(v.y()), Exact.of(v.z()));
        }

        V plus(V o) {
            return new V(x.add(o.x, MC), y.add(o.y, MC), z.add(o.z, MC));
        }

        V minus(V o) {
            return new V(x.subtract(o.x, MC), y.subtract(o.y, MC), z.subtract(o.z, MC));
        }

        V scale(BigDecimal s) {
            return new V(x.multiply(s, MC), y.multiply(s, MC), z.multiply(s, MC));
        }

        BigDecimal dot(V o) {
            return x.multiply(o.x, MC).add(y.multiply(o.y, MC), MC).add(z.multiply(o.z, MC), MC);
        }

        V cross(V o) {
            return new V(y.multiply(o.z, MC).subtract(z.multiply(o.y, MC), MC),
                    z.multiply(o.x, MC).subtract(x.multiply(o.z, MC), MC),
                    x.multiply(o.y, MC).subtract(y.multiply(o.x, MC), MC));
        }

        BigDecimal norm() {
            return dot(this).sqrt(MC);
        }

        double length() {
            return norm().doubleValue();
        }

        V unit() {
            return scale(BigDecimal.ONE.divide(norm(), MC));
        }

        V m() {
            return new V(x, z, y.negate());
        }

        V mt() {
            return new V(x, z.negate(), y);
        }
    }

    record Q(BigDecimal w, V u) {
        static Q normalised(double w, double x, double y, double z) {
            V u = V.of(new Vector3(x, y, z));
            BigDecimal norm = Exact.of(w).pow(2).add(u.dot(u), MC).sqrt(MC);
            BigDecimal inverse = BigDecimal.ONE.divide(norm, MC);
            return new Q(Exact.of(w).multiply(inverse, MC), u.scale(inverse));
        }

        Q conjugate() {
            return new Q(w, u.scale(BigDecimal.ONE.negate()));
        }

        Q times(Q b) {
            return new Q(w.multiply(b.w, MC).subtract(u.dot(b.u), MC),
                    b.u.scale(w).plus(u.scale(b.w)).plus(u.cross(b.u)));
        }

        V apply(V v) {
            return times(new Q(BigDecimal.ZERO, v)).times(conjugate()).u;
        }

        /** The angle in radians of the rotation taking this one to {@code r}. */
        double angleTo(Rotation r) {
            Q diff = conjugate().times(normalised(r.w(), r.x(), r.y(), r.z()));
            return 2 * Math.atan2(diff.u.length(), Math.abs(diff.w.doubleValue()));
        }
    }
}
