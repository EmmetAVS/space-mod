package core07;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The two-body conic through a state, in 50-digit arithmetic, from the textbook relations alone. The
 * doubles of the state and of mu are taken as exact. Times are seconds after the state.
 */
final class Kep {
    private static final MathContext MC = new MathContext(50, RoundingMode.HALF_EVEN);
    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal PI =
        new BigDecimal("3.14159265358979323846264338327950288419716939937510582097494459");
    private static final BigDecimal TWO_PI = PI.multiply(TWO);
    private static final BigDecimal TINY = BigDecimal.ONE.movePointLeft(55);

    final boolean closed;
    private final BigDecimal[] r0v;
    private final BigDecimal[] v0v;
    private final BigDecimal r0;
    private final BigDecimal alpha;
    final BigDecimal e;
    private final BigDecimal n;
    private final BigDecimal anomaly0;
    private final BigDecimal mean0;

    Kep(StateVector s, double muDouble) {
        BigDecimal mu = new BigDecimal(muDouble);
        r0v = vec(s.position());
        v0v = vec(s.velocity());
        r0 = dot(r0v, r0v).sqrt(MC);
        BigDecimal v2 = dot(v0v, v0v);
        BigDecimal rv = dot(r0v, v0v);
        alpha = TWO.divide(r0, MC).subtract(v2.divide(mu, MC), MC);
        closed = alpha.signum() > 0;
        BigDecimal abs = alpha.abs();
        n = mu.multiply(abs.multiply(abs, MC).multiply(abs, MC), MC).sqrt(MC);
        BigDecimal ecos = ONE.subtract(r0.multiply(alpha, MC), MC);
        BigDecimal esin = rv.multiply(abs.divide(mu, MC).sqrt(MC), MC);
        if (closed) {
            e = ecos.multiply(ecos, MC).add(esin.multiply(esin, MC), MC).sqrt(MC);
            anomaly0 = atan2(esin, ecos);
            mean0 = anomaly0.subtract(esin, MC);
        } else {
            e = ecos.multiply(ecos, MC).subtract(esin.multiply(esin, MC), MC).sqrt(MC);
            BigDecimal sinh = esin.divide(e, MC);
            anomaly0 = ln(sinh.add(sinh.multiply(sinh, MC).add(ONE).sqrt(MC), MC));
            mean0 = esin.subtract(anomaly0, MC);
        }
    }

    double eccentricity() {
        return e.doubleValue();
    }

    double periodSeconds() {
        return TWO_PI.divide(n, MC).doubleValue();
    }

    double periapsisDistance() {
        return ONE.subtract(e).divide(alpha, MC).doubleValue();
    }

    double apoapsisDistance() {
        return ONE.add(e).divide(alpha, MC).doubleValue();
    }

    /** Times in [fromSeconds, toSeconds] with mean anomaly {@code mean} (+ 2 pi k when closed). */
    private List<Double> times(BigDecimal mean, double fromSeconds, double toSeconds) {
        List<Double> out = new ArrayList<>();
        BigDecimal t = mean.subtract(mean0, MC).divide(n, MC);
        if (!closed) {
            double x = t.doubleValue();
            if (x >= fromSeconds && x <= toSeconds) {
                out.add(t.multiply(BigDecimal.valueOf(1_000_000), MC).doubleValue());
            }
            return out;
        }
        BigDecimal period = TWO_PI.divide(n, MC);
        long k = (long) Math.ceil((fromSeconds - t.doubleValue()) / period.doubleValue()) - 1;
        for (;; k++) {
            BigDecimal x = t.add(period.multiply(BigDecimal.valueOf(k), MC), MC);
            if (x.doubleValue() > toSeconds) {
                return out;
            }
            if (x.doubleValue() >= fromSeconds) {
                out.add(x.multiply(BigDecimal.valueOf(1_000_000), MC).doubleValue());
            }
        }
    }

    /** Periapsis times in microseconds after the state. */
    List<Double> periapsides(double fromSeconds, double toSeconds) {
        return times(BigDecimal.ZERO, fromSeconds, toSeconds);
    }

    List<Double> apoapsides(double fromSeconds, double toSeconds) {
        return closed ? times(PI, fromSeconds, toSeconds) : new ArrayList<>();
    }

    /** Times in microseconds after the state at which the radius equals {@code distance}, sorted. */
    List<Double> radiusCrossings(double distance, double fromSeconds, double toSeconds) {
        BigDecimal d = new BigDecimal(distance);
        BigDecimal c = ONE.subtract(d.multiply(alpha, MC)).divide(e, MC);
        List<Double> out = new ArrayList<>();
        if (closed) {
            if (c.abs().compareTo(ONE) >= 0) {
                return out;
            }
            BigDecimal anomaly = atan2(ONE.subtract(c.multiply(c, MC)).sqrt(MC), c);
            BigDecimal mean = anomaly.subtract(e.multiply(sin(anomaly), MC), MC);
            out.addAll(times(mean, fromSeconds, toSeconds));
            out.addAll(times(mean.negate(), fromSeconds, toSeconds));
        } else {
            if (c.compareTo(ONE) <= 0) {
                return out;
            }
            BigDecimal h = ln(c.add(c.multiply(c, MC).subtract(ONE).sqrt(MC), MC));
            BigDecimal ex = exp(h);
            BigDecimal sinh = ex.subtract(ONE.divide(ex, MC)).divide(TWO, MC);
            BigDecimal mean = e.multiply(sinh, MC).subtract(h, MC);
            out.addAll(times(mean, fromSeconds, toSeconds));
            out.addAll(times(mean.negate(), fromSeconds, toSeconds));
        }
        out.sort(Double::compare);
        return out;
    }

    /** Position of a closed orbit {@code micros} after the state. */
    BigDecimal[] position(long micros) {
        if (!closed) {
            throw new IllegalStateException("closed orbits only");
        }
        BigDecimal tau = BigDecimal.valueOf(micros).movePointLeft(6);
        BigDecimal mean = mean0.add(n.multiply(tau, MC), MC);
        double m = mean.remainder(TWO_PI, MC).doubleValue();
        double ed = e.doubleValue();
        double x = m + ed * Math.sin(m);
        for (int i = 0; i < 30; i++) {
            x -= (x - ed * Math.sin(x) - m) / (1 - ed * Math.cos(x));
        }
        BigDecimal anomaly = new BigDecimal(x);
        BigDecimal reduced = mean.remainder(TWO_PI, MC);
        for (int i = 0; i < 4; i++) {
            BigDecimal f = anomaly.subtract(e.multiply(sin(anomaly), MC), MC).subtract(reduced, MC);
            anomaly = anomaly.subtract(f.divide(ONE.subtract(e.multiply(cos(anomaly), MC)), MC), MC);
        }
        BigDecimal delta = anomaly.subtract(anomaly0, MC).remainder(TWO_PI, MC);
        BigDecimal a = ONE.divide(alpha, MC);
        BigDecimal f = ONE.subtract(a.divide(r0, MC).multiply(ONE.subtract(cos(delta)), MC), MC);
        BigDecimal wrapped = mean.subtract(mean0, MC);
        BigDecimal turns = wrapped.subtract(delta.subtract(e.multiply(sin(anomaly), MC)
            .subtract(e.multiply(sin(anomaly0), MC)), MC), MC).divide(TWO_PI, 0, RoundingMode.HALF_EVEN);
        BigDecimal reducedTau = tau.subtract(turns.multiply(TWO_PI, MC).divide(n, MC), MC);
        BigDecimal g = reducedTau.subtract(delta.subtract(sin(delta), MC).divide(n, MC), MC);
        BigDecimal[] out = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            out[i] = f.multiply(r0v[i], MC).add(g.multiply(v0v[i], MC), MC);
        }
        return out;
    }

    static double distance(BigDecimal[] a, BigDecimal[] b) {
        BigDecimal[] d = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            d[i] = a[i].subtract(b[i], MC);
        }
        return dot(d, d).sqrt(MC).doubleValue();
    }

    static BigDecimal[] vec(Vector3 v) {
        return new BigDecimal[] {new BigDecimal(v.x()), new BigDecimal(v.y()), new BigDecimal(v.z())};
    }

    private static BigDecimal dot(BigDecimal[] a, BigDecimal[] b) {
        return a[0].multiply(b[0], MC).add(a[1].multiply(b[1], MC), MC).add(a[2].multiply(b[2], MC), MC);
    }

    static BigDecimal sin(BigDecimal x) {
        BigDecimal y = x.remainder(TWO_PI, MC);
        if (y.compareTo(PI) > 0) {
            y = y.subtract(TWO_PI, MC);
        } else if (y.compareTo(PI.negate()) < 0) {
            y = y.add(TWO_PI, MC);
        }
        BigDecimal y2 = y.multiply(y, MC);
        BigDecimal term = y;
        BigDecimal sum = y;
        for (int k = 2; term.abs().compareTo(TINY) > 0; k += 2) {
            term = term.multiply(y2, MC).divide(BigDecimal.valueOf((long) k * (k + 1)), MC).negate();
            sum = sum.add(term, MC);
        }
        return sum;
    }

    static BigDecimal cos(BigDecimal x) {
        return sin(x.add(PI.divide(TWO, MC), MC));
    }

    private static BigDecimal atan(BigDecimal x) {
        BigDecimal y = x;
        int halvings = 4;
        for (int i = 0; i < halvings; i++) {
            y = y.divide(ONE.add(ONE.add(y.multiply(y, MC)).sqrt(MC)), MC);
        }
        BigDecimal y2 = y.multiply(y, MC);
        BigDecimal power = y;
        BigDecimal sum = y;
        for (int k = 3; power.abs().compareTo(TINY) > 0; k += 2) {
            power = power.multiply(y2, MC).negate();
            sum = sum.add(power.divide(BigDecimal.valueOf(k), MC), MC);
        }
        return sum.multiply(BigDecimal.valueOf(1L << halvings), MC);
    }

    private static BigDecimal atan2(BigDecimal y, BigDecimal x) {
        BigDecimal half = PI.divide(TWO, MC);
        if (x.signum() == 0 && y.signum() == 0) {
            return BigDecimal.ZERO;
        }
        if (x.abs().compareTo(y.abs()) >= 0) {
            BigDecimal a = atan(y.divide(x, MC));
            if (x.signum() > 0) {
                return a;
            }
            return y.signum() >= 0 ? a.add(PI, MC) : a.subtract(PI, MC);
        }
        BigDecimal a = atan(x.divide(y, MC));
        return y.signum() > 0 ? half.subtract(a, MC) : half.negate().subtract(a, MC);
    }

    private static BigDecimal exp(BigDecimal x) {
        int squarings = 0;
        BigDecimal y = x;
        while (y.abs().compareTo(new BigDecimal("0.25")) > 0) {
            y = y.divide(TWO, MC);
            squarings++;
        }
        BigDecimal term = ONE;
        BigDecimal sum = ONE;
        for (int k = 1; term.abs().compareTo(TINY) > 0; k++) {
            term = term.multiply(y, MC).divide(BigDecimal.valueOf(k), MC);
            sum = sum.add(term, MC);
        }
        for (int i = 0; i < squarings; i++) {
            sum = sum.multiply(sum, MC);
        }
        return sum;
    }

    private static BigDecimal ln(BigDecimal x) {
        BigDecimal y = new BigDecimal(Math.log(x.doubleValue()));
        for (int i = 0; i < 4; i++) {
            BigDecimal e = exp(y);
            y = y.add(x.subtract(e, MC).divide(e, MC), MC);
        }
        return y;
    }
}
