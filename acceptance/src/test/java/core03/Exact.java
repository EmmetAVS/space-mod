package core03;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import spacemod.frames.Rotation;
import spacemod.orbit.Vector3;

/**
 * Exact values of the contract's formulas, in decimal arithmetic at 110 significant digits.
 * Nothing here calls the code under test; {@link Rotation} and {@link Vector3} are only read
 * through their record accessors.
 */
final class Exact {
    static final MathContext MC = new MathContext(110, RoundingMode.HALF_EVEN);
    static final MathContext WIDE = new MathContext(190, RoundingMode.HALF_EVEN);
    static final BigDecimal EPS = new BigDecimal(0x1p-53);
    static final BigDecimal FLOOR = new BigDecimal("1e-12");
    static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000L);
    static final BigDecimal ZERO = BigDecimal.ZERO;
    static final BigDecimal ONE = BigDecimal.ONE;
    static final BigDecimal PI = pi();

    private Exact() {}

    static BigDecimal d(double x) {
        return new BigDecimal(x);
    }

    static BigDecimal add(BigDecimal a, BigDecimal b) {
        return a.add(b, MC);
    }

    static BigDecimal sub(BigDecimal a, BigDecimal b) {
        return a.subtract(b, MC);
    }

    static BigDecimal mul(BigDecimal a, BigDecimal b) {
        return a.multiply(b, MC);
    }

    static BigDecimal div(BigDecimal a, BigDecimal b) {
        return a.divide(b, MC);
    }

    /** factor * eps * scale. */
    static BigDecimal eps(double factor, BigDecimal scale) {
        return mul(mul(d(factor), EPS), scale);
    }

    static BigDecimal eps(BigDecimal factor, BigDecimal scale) {
        return mul(mul(factor, EPS), scale);
    }

    private static BigDecimal atanInverse(int n) {
        BigDecimal x = ONE.divide(BigDecimal.valueOf(n), WIDE);
        BigDecimal x2 = x.multiply(x, WIDE);
        BigDecimal power = x;
        BigDecimal sum = x;
        BigDecimal tiny = new BigDecimal("1e-200");
        for (int k = 1; power.abs().compareTo(tiny) > 0; k++) {
            power = power.multiply(x2, WIDE);
            BigDecimal term = power.divide(BigDecimal.valueOf(2L * k + 1), WIDE);
            sum = (k % 2 == 0) ? sum.add(term, WIDE) : sum.subtract(term, WIDE);
        }
        return sum;
    }

    private static BigDecimal pi() {
        return atanInverse(5).multiply(BigDecimal.valueOf(16), WIDE)
                .subtract(atanInverse(239).multiply(BigDecimal.valueOf(4), WIDE), WIDE);
    }

    /** {sin a, cos a}; valid for |a| up to far beyond anything the suite uses. */
    static BigDecimal[] sinCos(BigDecimal a) {
        BigDecimal twoPi = PI.multiply(BigDecimal.valueOf(2), WIDE);
        BigDecimal k = a.divide(twoPi, WIDE).setScale(0, RoundingMode.HALF_EVEN);
        BigDecimal x = a.subtract(k.multiply(twoPi, WIDE), WIDE).round(MC);
        BigDecimal x2 = mul(x, x);
        BigDecimal tiny = new BigDecimal("1e-125");
        BigDecimal sin = x;
        BigDecimal term = x;
        for (int n = 1; term.abs().compareTo(tiny) > 0; n++) {
            term = div(mul(term, x2), BigDecimal.valueOf(-(2L * n) * (2L * n + 1)));
            sin = add(sin, term);
        }
        BigDecimal cos = ONE;
        term = ONE;
        for (int n = 1; term.abs().compareTo(tiny) > 0; n++) {
            term = div(mul(term, x2), BigDecimal.valueOf(-(2L * n - 1) * (2L * n)));
            cos = add(cos, term);
        }
        return new BigDecimal[] {sin, cos};
    }

    record V(BigDecimal x, BigDecimal y, BigDecimal z) {
        static final V ZERO = new V(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        static V of(Vector3 v) {
            return new V(d(v.x()), d(v.y()), d(v.z()));
        }

        V plus(V o) {
            return new V(add(x, o.x), add(y, o.y), add(z, o.z));
        }

        V minus(V o) {
            return new V(sub(x, o.x), sub(y, o.y), sub(z, o.z));
        }

        V scale(BigDecimal s) {
            return new V(mul(x, s), mul(y, s), mul(z, s));
        }

        BigDecimal dot(V o) {
            return add(add(mul(x, o.x), mul(y, o.y)), mul(z, o.z));
        }

        V cross(V o) {
            return new V(sub(mul(y, o.z), mul(z, o.y)),
                    sub(mul(z, o.x), mul(x, o.z)),
                    sub(mul(x, o.y), mul(y, o.x)));
        }

        BigDecimal norm() {
            return dot(this).sqrt(MC);
        }

        V unit() {
            BigDecimal n = norm();
            return new V(div(x, n), div(y, n), div(z, n));
        }

        /** M of CORE-02 section 5. */
        V m() {
            return new V(x, z, y.negate());
        }

        /** M transposed. */
        V mt() {
            return new V(x, z.negate(), y);
        }

        @Override
        public String toString() {
            MathContext p = new MathContext(25);
            return "(" + x.round(p) + ", " + y.round(p) + ", " + z.round(p) + ")";
        }
    }

    /** A quaternion, not necessarily of unit norm; it denotes the rotation of itself / its norm. */
    record Q(BigDecimal w, BigDecimal x, BigDecimal y, BigDecimal z) {
        static Q of(Rotation r) {
            return new Q(d(r.w()), d(r.x()), d(r.y()), d(r.z()));
        }

        static Q of(double w, double x, double y, double z) {
            return new Q(d(w), d(x), d(y), d(z));
        }

        Q mul(Q o) {
            return new Q(
                    sub(sub(sub(Exact.mul(w, o.w), Exact.mul(x, o.x)), Exact.mul(y, o.y)), Exact.mul(z, o.z)),
                    sub(add(add(Exact.mul(w, o.x), Exact.mul(x, o.w)), Exact.mul(y, o.z)), Exact.mul(z, o.y)),
                    add(add(sub(Exact.mul(w, o.y), Exact.mul(x, o.z)), Exact.mul(y, o.w)), Exact.mul(z, o.x)),
                    add(sub(add(Exact.mul(w, o.z), Exact.mul(x, o.y)), Exact.mul(y, o.x)), Exact.mul(z, o.w)));
        }

        Q conj() {
            return new Q(w, x.negate(), y.negate(), z.negate());
        }

        BigDecimal norm2() {
            return add(add(Exact.mul(w, w), Exact.mul(x, x)), add(Exact.mul(y, y), Exact.mul(z, z)));
        }

        V rotate(V v) {
            Q p = mul(new Q(BigDecimal.ZERO, v.x, v.y, v.z)).mul(conj());
            BigDecimal n2 = norm2();
            return new V(div(p.x, n2), div(p.y, n2), div(p.z, n2));
        }

        @Override
        public String toString() {
            MathContext p = new MathContext(25);
            return "(" + w.round(p) + ", " + x.round(p) + ", " + y.round(p) + ", " + z.round(p) + ")";
        }
    }

    /** Angle, in radians in [0, pi], of the rotation taking {@code exact} to {@code got}. */
    static double angle(Q exact, Q got) {
        Q p = exact.conj().mul(got);
        BigDecimal vec = new V(p.x, p.y, p.z).norm();
        BigDecimal w = p.w.abs();
        BigDecimal scale = add(vec, w);
        return 2 * Math.atan2(div(vec, scale).doubleValue(), div(w, scale).doubleValue());
    }

    /** Position and velocity. */
    record PV(V r, V v) {}
}
