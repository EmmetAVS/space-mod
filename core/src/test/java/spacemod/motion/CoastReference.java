package spacemod.motion;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The exact two-body motion of a state's doubles, in 100-digit decimal arithmetic (CORE-14 R2).
 * It uses the classical eccentric and hyperbolic anomaly differences from the start and the Lagrange
 * coefficients, so it shares neither formula nor code with the engine, which works from periapsis.
 * {@code CoastAccuracyTest} checks it against the references of tools/reference, which are a third
 * formulation.
 */
final class CoastReference {
    static final MathContext MC = new MathContext(100);
    static final BigDecimal TWO = BigDecimal.valueOf(2);
    static final BigDecimal ONE = BigDecimal.ONE;
    static final BigDecimal PI = pi();
    static final BigDecimal TWO_PI = PI.multiply(TWO, MC);
    private static final BigDecimal TINY = new BigDecimal("1e-40");

    final BigDecimal[] r = new BigDecimal[3];
    final BigDecimal[] v = new BigDecimal[3];
    final BigDecimal mu;
    final BigDecimal r0;
    final BigDecimal alpha;
    final BigDecimal sigma;
    final BigDecimal rootMu;

    BigDecimal[] pos = new BigDecimal[3];
    BigDecimal[] vel = new BigDecimal[3];

    CoastReference(StateVector s, double mu) {
        double[] a = {s.position().x(), s.position().y(), s.position().z()};
        double[] b = {s.velocity().x(), s.velocity().y(), s.velocity().z()};
        for (int i = 0; i < 3; i++) {
            r[i] = new BigDecimal(a[i]);
            v[i] = new BigDecimal(b[i]);
        }
        this.mu = new BigDecimal(mu);
        rootMu = this.mu.sqrt(MC);
        r0 = dot(r, r).sqrt(MC);
        alpha = TWO.divide(r0, MC).subtract(dot(v, v).divide(this.mu, MC), MC);
        sigma = dot(r, v).divide(rootMu, MC);
    }

    static BigDecimal dot(BigDecimal[] a, BigDecimal[] b) {
        return a[0].multiply(b[0]).add(a[1].multiply(b[1])).add(a[2].multiply(b[2]));
    }

    /** Sets pos and vel for the instant {@code to} of a state given at {@code from}. */
    CoastReference at(long from, long to) {
        return after(new BigDecimal(BigInteger.valueOf(to).subtract(BigInteger.valueOf(from)), 6));
    }

    /** Position and velocity error over the limits of CORE-14 R2; the larger. */
    double overLimit(StateVector start, StateVector out) {
        return Math.max(
                positionError(out.position()) / (0.01 + 1e-14 * Math.max(start.position().norm(), distance())),
                velocityError(out.velocity()) / (1e-5 + 1e-14 * Math.max(start.velocity().norm(), speed())));
    }

    BigDecimal period() {
        return TWO_PI.divide(rootMu.multiply(alpha, MC).multiply(alpha.sqrt(MC), MC), MC);
    }

    /** Sets pos and vel for an elapsed time in seconds. */
    CoastReference after(BigDecimal t) {
        BigDecimal f;
        BigDecimal g;
        BigDecimal fd;
        BigDecimal gd;
        if (alpha.signum() > 0) {
            BigDecimal a = ONE.divide(alpha, MC);
            BigDecimal ra = alpha.sqrt(MC);
            BigDecimal n = rootMu.multiply(alpha, MC).multiply(ra, MC);
            BigDecimal c = ONE.subtract(alpha.multiply(r0, MC), MC);
            BigDecimal s = sigma.multiply(ra, MC);
            BigDecimal m = n.multiply(t, MC);
            m = m.subtract(TWO_PI.multiply(m.divide(TWO_PI, MC).setScale(0, RoundingMode.HALF_EVEN), MC), MC);
            double cd = c.doubleValue();
            double sd = s.doubleValue();
            double md = m.doubleValue();
            double near = alpha.multiply(r0, MC).doubleValue();
            double lo = -7;
            double hi = 7;
            for (int i = 0; i < 120; i++) {
                double x = 0.5 * (lo + hi);
                if (near * x + cd * minusSine(x, -1) + 2 * sd * Math.sin(x / 2) * Math.sin(x / 2) > md) {
                    hi = x;
                } else {
                    lo = x;
                }
            }
            BigDecimal x = new BigDecimal(0.5 * (lo + hi));
            BigDecimal[] in = {BigDecimal.valueOf(-7), BigDecimal.valueOf(7)};
            BigDecimal sin;
            BigDecimal cos;
            for (int i = 0; ; i++) {
                sin = sin(x);
                cos = cos(x);
                BigDecimal fx = x.subtract(c.multiply(sin, MC)).add(s.multiply(ONE.subtract(cos), MC)).subtract(m);
                BigDecimal d = fx.divide(ONE.subtract(c.multiply(cos, MC)).add(s.multiply(sin, MC)), MC);
                x = step(in, x, fx, d);
                if (small(d, x)) {
                    break;
                }
                if (i > 2000) {
                    throw new IllegalStateException("reference did not converge");
                }
            }
            sin = sin(x);
            cos = cos(x);
            BigDecimal omc = ONE.subtract(cos);
            BigDecimal rf = a.multiply(ONE.subtract(c.multiply(cos, MC)).add(s.multiply(sin, MC)), MC);
            f = ONE.subtract(a.multiply(omc, MC).divide(r0, MC));
            g = m.subtract(x).add(sin).divide(n, MC);
            fd = rootMu.multiply(a.sqrt(MC), MC).multiply(sin, MC).divide(rf.multiply(r0, MC), MC).negate();
            gd = ONE.subtract(a.multiply(omc, MC).divide(rf, MC));
        } else if (alpha.signum() < 0) {
            BigDecimal a = ONE.divide(alpha, MC).negate();
            BigDecimal ra = alpha.negate().sqrt(MC);
            BigDecimal n = rootMu.multiply(alpha.negate(), MC).multiply(ra, MC);
            BigDecimal c = ONE.subtract(alpha.multiply(r0, MC), MC);
            BigDecimal s = sigma.multiply(ra, MC);
            BigDecimal m = n.multiply(t, MC);
            double cd = c.doubleValue();
            double sd = s.doubleValue();
            double md = m.doubleValue();
            double near = -alpha.multiply(r0, MC).doubleValue();
            double lo = -200;
            double hi = 200;
            for (int i = 0; i < 120; i++) {
                double x = 0.5 * (lo + hi);
                double h = Math.sinh(x / 2);
                if (near * Math.sinh(x) + minusSine(x, 1) + 2 * sd * h * h > md) {
                    hi = x;
                } else {
                    lo = x;
                }
            }
            BigDecimal x = new BigDecimal(0.5 * (lo + hi));
            BigDecimal[] in = {BigDecimal.valueOf(-200), BigDecimal.valueOf(200)};
            BigDecimal sinh;
            BigDecimal cosh;
            for (int i = 0; ; i++) {
                BigDecimal ex = exp(x);
                BigDecimal inv = ONE.divide(ex, MC);
                sinh = ex.subtract(inv).divide(TWO, MC);
                cosh = ex.add(inv).divide(TWO, MC);
                BigDecimal fx = c.multiply(sinh, MC).add(s.multiply(cosh.subtract(ONE), MC)).subtract(x).subtract(m);
                BigDecimal d = fx.divide(c.multiply(cosh, MC).add(s.multiply(sinh, MC)).subtract(ONE), MC);
                x = step(in, x, fx, d);
                if (small(d, x)) {
                    break;
                }
                if (i > 2000) {
                    throw new IllegalStateException("reference did not converge");
                }
            }
            BigDecimal chm = cosh.subtract(ONE);
            BigDecimal rf = a.multiply(c.multiply(cosh, MC).add(s.multiply(sinh, MC)).subtract(ONE), MC);
            f = ONE.subtract(a.multiply(chm, MC).divide(r0, MC));
            g = m.subtract(sinh).add(x).divide(n, MC);
            fd = rootMu.multiply(a.sqrt(MC), MC).multiply(sinh, MC).divide(rf.multiply(r0, MC), MC).negate();
            gd = ONE.subtract(a.multiply(chm, MC).divide(rf, MC));
        } else {
            // r0 x + sigma x^2/2 + x^3/6 = sqrt(mu) t, increasing in x.
            BigDecimal six = BigDecimal.valueOf(6);
            BigDecimal w = rootMu.multiply(t, MC);
            double lo = -1e20;
            double hi = 1e20;
            for (int i = 0; i < 200; i++) {
                double x = 0.5 * (lo + hi);
                if (r0.doubleValue() * x + sigma.doubleValue() * x * x / 2 + x * x * x / 6 > w.doubleValue()) {
                    hi = x;
                } else {
                    lo = x;
                }
            }
            BigDecimal x = new BigDecimal(0.5 * (lo + hi));
            BigDecimal[] in = {new BigDecimal(-1e20), new BigDecimal(1e20)};
            BigDecimal rf;
            for (int i = 0; ; i++) {
                BigDecimal x2 = x.multiply(x, MC).divide(TWO, MC);
                BigDecimal fx = r0.multiply(x, MC).add(sigma.multiply(x2, MC))
                        .add(x2.multiply(x, MC).divide(BigDecimal.valueOf(3), MC)).subtract(w);
                rf = r0.add(sigma.multiply(x, MC)).add(x2);
                BigDecimal d = fx.divide(rf, MC);
                x = step(in, x, fx, d);
                if (small(d, x)) {
                    break;
                }
                if (i > 2000) {
                    throw new IllegalStateException("reference did not converge");
                }
            }
            BigDecimal u2 = x.multiply(x, MC).divide(TWO, MC);
            f = ONE.subtract(u2.divide(r0, MC));
            g = t.subtract(x.multiply(x, MC).multiply(x, MC).divide(six.multiply(rootMu, MC), MC));
            fd = rootMu.multiply(x, MC).divide(rf.multiply(r0, MC), MC).negate();
            gd = ONE.subtract(u2.divide(rf, MC));
        }
        for (int i = 0; i < 3; i++) {
            pos[i] = f.multiply(r[i], MC).add(g.multiply(v[i], MC));
            vel[i] = fd.multiply(r[i], MC).add(gd.multiply(v[i], MC));
        }
        return this;
    }

    /** Newton's step from x, or the middle of the bracket if the step leaves it. */
    private static BigDecimal step(BigDecimal[] in, BigDecimal x, BigDecimal fx, BigDecimal d) {
        if (fx.signum() > 0) {
            in[1] = x;
        } else {
            in[0] = x;
        }
        BigDecimal next = x.subtract(d, MC);
        boolean inside = next.compareTo(in[0]) >= 0 && next.compareTo(in[1]) <= 0;
        return inside || small(d, x) ? next : in[0].add(in[1]).divide(TWO, MC);
    }

    /** x - sin x (sign -1) or sinh x - x (sign 1), without cancellation. For the first guess only. */
    private static double minusSine(double x, int sign) {
        if (Math.abs(x) > 1) {
            return sign < 0 ? x - Math.sin(x) : Math.sinh(x) - x;
        }
        double term = x * x * x / 6;
        double sum = 0;
        for (int k = 1; k < 12; k++) {
            sum += term;
            term *= sign * x * x / ((2 * k + 2) * (2 * k + 3));
        }
        return sum;
    }

    /** Newton converges quadratically, so after a step of 1e-40 of x about 1e-80 of it is left. */
    private static boolean small(BigDecimal d, BigDecimal x) {
        return d.signum() == 0 || d.abs().compareTo(x.abs().multiply(TINY, MC)) < 0;
    }

    double distance() {
        return Math.sqrt(dot(pos, pos).doubleValue());
    }

    double speed() {
        return Math.sqrt(dot(vel, vel).doubleValue());
    }

    double positionError(Vector3 p) {
        return error(p, pos);
    }

    double velocityError(Vector3 p) {
        return error(p, vel);
    }

    private static double error(Vector3 p, BigDecimal[] q) {
        double x = new BigDecimal(p.x()).subtract(q[0]).doubleValue();
        double y = new BigDecimal(p.y()).subtract(q[1]).doubleValue();
        double z = new BigDecimal(p.z()).subtract(q[2]).doubleValue();
        return Math.sqrt(x * x + y * y + z * z);
    }

    // sin and cos by Taylor series after dividing the argument by 2^10.

    static BigDecimal sin(BigDecimal x) {
        // sin x = 2 sin(x/2) cos(x/2) loses nothing at 100 digits.
        BigDecimal[] sc = sinCos(x);
        return sc[0];
    }

    static BigDecimal cos(BigDecimal x) {
        return sinCos(x)[1];
    }

    private static BigDecimal[] sinCos(BigDecimal x) {
        BigDecimal y = x.divide(BigDecimal.valueOf(1024), MC);
        BigDecimal y2 = y.multiply(y, MC).negate();
        // versine form keeps the doubling free of cancellation: w = 1 - cos
        BigDecimal s = BigDecimal.ZERO;
        BigDecimal w = BigDecimal.ZERO;
        BigDecimal term = y;
        BigDecimal wt = y.multiply(y, MC).divide(TWO, MC);
        for (int k = 1; k < 60; k++) {
            s = s.add(term);
            w = w.add(wt);
            term = term.multiply(y2, MC).divide(BigDecimal.valueOf((long) (2 * k) * (2 * k + 1)), MC);
            wt = wt.multiply(y2, MC).divide(BigDecimal.valueOf((long) (2 * k + 1) * (2 * k + 2)), MC);
            if (term.signum() == 0 || term.abs().compareTo(new BigDecimal("1e-110")) < 0) {
                break;
            }
        }
        for (int i = 0; i < 10; i++) {
            BigDecimal s2 = TWO.multiply(s).multiply(ONE.subtract(w), MC);
            w = TWO.multiply(s).multiply(s, MC);
            s = s2;
        }
        return new BigDecimal[] {s, ONE.subtract(w)};
    }

    static BigDecimal exp(BigDecimal x) {
        BigDecimal y = x.divide(BigDecimal.valueOf(1 << 16), MC);
        BigDecimal sum = ONE;
        BigDecimal term = ONE;
        for (int k = 1; k < 80; k++) {
            term = term.multiply(y, MC).divide(BigDecimal.valueOf(k), MC);
            sum = sum.add(term);
            if (term.signum() == 0 || term.abs().compareTo(new BigDecimal("1e-108")) < 0) {
                break;
            }
        }
        for (int i = 0; i < 16; i++) {
            sum = sum.multiply(sum, MC);
        }
        return sum;
    }

    private static BigDecimal pi() {
        // Machin: 16 atan(1/5) - 4 atan(1/239)
        return BigDecimal.valueOf(16).multiply(atanInv(5)).subtract(BigDecimal.valueOf(4).multiply(atanInv(239)))
                .round(MC);
    }

    private static BigDecimal atanInv(int n) {
        BigInteger one = BigInteger.TEN.pow(120);
        BigInteger term = one.divide(BigInteger.valueOf(n));
        BigInteger sum = term;
        BigInteger n2 = BigInteger.valueOf((long) n * n);
        for (int k = 1; term.signum() != 0; k++) {
            term = term.divide(n2);
            BigInteger q = term.divide(BigInteger.valueOf(2L * k + 1));
            sum = k % 2 == 1 ? sum.subtract(q) : sum.add(q);
        }
        return new BigDecimal(sum, 120);
    }
}
