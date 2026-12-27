package spacemod.orbit;

import java.util.ArrayList;
import java.util.List;

/** Prototype: PreciseLeg's double-double number, on its own. */
record DD(double hi, double lo) {
        static final DD TWO_PI = new DD(2.0 * Math.PI, 2.4492935982947064e-16);

        static DD of(double x) {
            return new DD(x, 0.0);
        }

        static DD product(double a, double b) {
            double p = a * b;
            return new DD(p, Math.fma(a, b, -p));
        }

        private static DD normal(double a, double b) {
            double s = a + b;
            return new DD(s, b - (s - a));
        }

        DD plus(DD o) {
            double s = hi + o.hi;
            double t = s - hi;
            double e = (hi - (s - t)) + (o.hi - t);
            double u = lo + o.lo;
            double w = u - lo;
            double g = (lo - (u - w)) + (o.lo - w);
            double p = s + (e + u);
            return normal(p, (e + u) - (p - s) + g);
        }

        DD minus(DD o) {
            return plus(new DD(-o.hi, -o.lo));
        }

        DD times(DD o) {
            double p = hi * o.hi;
            return normal(p, Math.fma(hi, o.hi, -p) + (hi * o.lo + lo * o.hi));
        }

        DD scaled(double powerOfTwo) {
            return new DD(hi * powerOfTwo, lo * powerOfTwo);
        }

        DD over(DD o) {
            double q = hi / o.hi;
            DD rest = minus(o.times(of(q)));
            double q2 = rest.hi / o.hi;
            rest = rest.minus(o.times(of(q2)));
            DD n = normal(q, q2);
            return normal(n.hi, n.lo + rest.hi / o.hi);
        }

        DD sqrt() {
            double s = Math.sqrt(hi);
            return normal(s, minus(product(s, s)).hi / (2.0 * s));
        }
    
    /** 1/2! … 1/27!, as far as the series for |z| ≤ 1/2 needs. */
    private static final List<DD> INVERSE_FACTORIAL = inverseFactorials();

    /** 1/i! at index i; a list that cannot be written (CORE-13 R4). */
    private static List<DD> inverseFactorials() {
        List<DD> table = new ArrayList<>();
        DD x = DD.of(1.0);
        table.add(x);
        for (int i = 1; i < 28; i++) {
            x = x.over(DD.of(i));
            table.add(x);
        }
        return List.copyOf(table);
    }

    /** c0…c3 of z: series at z/4ⁿ, then n quadruplings of the argument (half-angle formulas). */
    static DD[] stumpff(DD z) {
        int n = 0;
        double scale = 1.0;
        while (Math.abs(z.hi) * scale > 0.5) {
            scale *= 0.25;
            n++;
        }
        DD x = new DD(z.hi * scale, z.lo * scale);
        DD minus = new DD(-x.hi, -x.lo);
        // Terms from 1/18! on are below 2^-53 of the sum, so doubles carry them.
        double t3 = 0.0;
        double t2 = 0.0;
        for (int i = INVERSE_FACTORIAL.size() - 1; i > 18; i -= 2) {
            t3 = Math.fma(t3, minus.hi, INVERSE_FACTORIAL.get(i).hi);
            t2 = Math.fma(t2, minus.hi, INVERSE_FACTORIAL.get(i - 1).hi);
        }
        DD c3 = DD.of(t3);
        DD c2 = DD.of(t2);
        for (int i = 17; i >= 3; i -= 2) {
            c3 = c3.times(minus).plus(INVERSE_FACTORIAL.get(i));
            c2 = c2.times(minus).plus(INVERSE_FACTORIAL.get(i - 1));
        }
        DD c1 = DD.of(1.0).minus(x.times(c3));
        DD c0 = DD.of(1.0).minus(x.times(c2));
        for (int i = 0; i < n; i++) {
            c3 = c2.plus(c0.times(c3)).scaled(0.25);
            c2 = c1.times(c1).scaled(0.5);
            c1 = c0.times(c1);
            c0 = c0.times(c0).scaled(2.0).minus(DD.of(1.0));
        }
        return new DD[] {c0, c1, c2, c3};
    }

}
