package spacemod.events;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Segment;
import spacemod.trajectory.TrajectoryResult;

/**
 * Apsis times of the conic through each hop's start state (CORE-07 R7).
 *
 * <p>Each hop's conic is taken from the doubles of its start state as if they were exact: the
 * eccentricity, the energy and the angle of the start state on its conic are computed in 50-digit
 * decimal arithmetic and only then rounded to doubles, so the time of an apsis is as accurate as a
 * double allows for any eccentricity of at least 10⁻³, not as accurate as the conditioning of
 * {@code r·v} would give. (The time of an apsis from a state is ill-conditioned for small
 * eccentricity: the timing error is about {@code ε |r||v| a / (e μ)}.)
 */
final class Apsides {
    /** Below this eccentricity a segment has no apsis events. */
    static final BigDecimal MIN_ECCENTRICITY = new BigDecimal("0.001");
    /** At most this many apsides of one kind in one hop; a smaller orbit is not searched further. */
    private static final long MAX_PER_HOP = 1_000_000L;
    private static final MathContext MC = new MathContext(50);

    record Apsis(EventKind kind, long instant, double distance) {}

    private Apsides() {}

    /** The apsides of {@code coast} at instants in {@code (from, to]}, in time order. */
    static List<Apsis> in(KeplerCoast coast, long from, long to) {
        List<Apsis> out = new ArrayList<>();
        if (from == Long.MAX_VALUE || from >= to) {
            return out;
        }
        long t = Math.max(from + 1, coast.start());
        while (t <= to) {
            Segment segment = coast.segment(t);
            segment(coast, segment, Math.max(from + 1, segment.start()),
                    Math.min(to, segment.end() - 1), out);
            if (segment.end() == Long.MAX_VALUE) {
                break;
            }
            t = segment.end();
        }
        out.sort(Comparator.comparingLong(Apsis::instant).thenComparing(Apsis::kind));
        return out;
    }

    private static void segment(KeplerCoast coast, Segment segment, long lo, long hi,
            List<Apsis> out) {
        if (lo > hi || !(coast.at(segment.start()) instanceof TrajectoryResult.Success start)) {
            return;
        }
        AstroState state = start.state();
        double mu = segment.mu();
        StateVector s = state.state();
        BigDecimal x = new BigDecimal(s.position().x());
        BigDecimal y = new BigDecimal(s.position().y());
        BigDecimal z = new BigDecimal(s.position().z());
        BigDecimal vx = new BigDecimal(s.velocity().x());
        BigDecimal vy = new BigDecimal(s.velocity().y());
        BigDecimal vz = new BigDecimal(s.velocity().z());
        BigDecimal r2 = x.multiply(x).add(y.multiply(y)).add(z.multiply(z));
        BigDecimal v2 = vx.multiply(vx).add(vy.multiply(vy)).add(vz.multiply(vz));
        BigDecimal rv = x.multiply(vx).add(y.multiply(vy)).add(z.multiply(vz));
        BigDecimal h2 = r2.multiply(v2).subtract(rv.multiply(rv));
        if (h2.signum() <= 0 || r2.signum() <= 0) {
            return;
        }
        BigDecimal rr = r2.sqrt(MC);
        BigDecimal muB = new BigDecimal(mu);
        BigDecimal energy = v2.divide(BigDecimal.valueOf(2), MC)
                .subtract(muB.divide(rr, MC), MC);
        BigDecimal e2 = BigDecimal.ONE.add(BigDecimal.valueOf(2).multiply(energy)
                .multiply(h2).divide(muB.multiply(muB), MC), MC);
        if (e2.signum() <= 0) {
            return;
        }
        BigDecimal e = e2.sqrt(MC);
        if (e.compareTo(MIN_ECCENTRICITY) < 0) {
            return;
        }
        BigDecimal p = h2.divide(muB, MC);
        BigDecimal h = h2.sqrt(MC);
        // e sin(ν) and e cos(ν), with ν the true anomaly of the start state.
        BigDecimal sinPart = rv.multiply(h).divide(muB.multiply(rr), MC);
        BigDecimal cosPart = p.divide(rr, MC).subtract(BigDecimal.ONE, MC);
        int conic = e2.compareTo(BigDecimal.ONE);
        double periapsisDistance = p.divide(BigDecimal.ONE.add(e, MC), MC).doubleValue();
        if (conic < 0) {
            BigDecimal oneMinusE2 = BigDecimal.ONE.subtract(e2, MC);
            BigDecimal root = oneMinusE2.sqrt(MC);
            double a = p.divide(oneMinusE2, MC).doubleValue();
            double eccentricAnomaly = StrictMath.atan2(root.multiply(sinPart, MC).doubleValue(),
                    e2.add(cosPart, MC).doubleValue());
            double oneMinusE = BigDecimal.ONE.subtract(e, MC).doubleValue();
            double mean = ellipticMinusSine(eccentricAnomaly)
                    + oneMinusE * StrictMath.sin(eccentricAnomaly);
            double n = Math.sqrt(mu / (a * a * a));
            double periodMicros = 2 * Math.PI / n * 1e6;
            double periapsisMicros = -mean / n * 1e6;
            double apoapsisDistance = p.divide(BigDecimal.ONE.subtract(e, MC), MC).doubleValue();
            periodic(segment, lo, hi, periapsisMicros, periodMicros, EventKind.PERIAPSIS,
                    periapsisDistance, out);
            periodic(segment, lo, hi, periapsisMicros + periodMicros / 2, periodMicros,
                    EventKind.APOAPSIS, apoapsisDistance, out);
            return;
        }
        double micros;
        if (conic > 0) {
            BigDecimal eMinus1 = e2.subtract(BigDecimal.ONE, MC);
            BigDecimal root = eMinus1.sqrt(MC);
            double a = p.divide(eMinus1, MC).doubleValue();
            double sinh = root.multiply(sinPart, MC)
                    .divide(e.multiply(p.divide(rr, MC), MC), MC).doubleValue();
            double hyperbolicAnomaly = asinh(sinh);
            double eMinusOne = e.subtract(BigDecimal.ONE, MC).doubleValue();
            double mean = sineHyperbolicMinus(hyperbolicAnomaly, sinh) + eMinusOne * sinh;
            micros = -mean / Math.sqrt(mu / (a * a * a)) * 1e6;
        } else {
            double tangent = sinPart.divide(p.divide(rr, MC), MC).doubleValue();
            double pd = p.doubleValue();
            micros = -0.5 * Math.sqrt(pd * pd * pd / mu) * (tangent + tangent * tangent * tangent / 3)
                    * 1e6;
        }
        long instant = segment.start() + Math.round(micros);
        if (instant >= lo && instant <= hi && Math.abs(micros) < 4e18) {
            out.add(new Apsis(EventKind.PERIAPSIS, instant, periapsisDistance));
        }
    }

    /** Adds the instants {@code start + round(first + k period)} that fall in {@code [lo, hi]}. */
    private static void periodic(Segment segment, long lo, long hi, double firstMicros,
            double periodMicros, EventKind kind, double distance, List<Apsis> out) {
        if (!(periodMicros > 0.0) || !Double.isFinite(periodMicros)) {
            return;
        }
        double from = (lo - segment.start()) - 0.5;
        double to = (hi - segment.start()) + 0.5;
        double kLow = Math.ceil((from - firstMicros) / periodMicros);
        double kHigh = Math.floor((to - firstMicros) / periodMicros);
        if (kHigh - kLow > MAX_PER_HOP) {
            kHigh = kLow + MAX_PER_HOP;
        }
        for (double k = kLow; k <= kHigh; k++) {
            long instant = segment.start() + Math.round(firstMicros + k * periodMicros);
            if (instant >= lo && instant <= hi) {
                out.add(new Apsis(kind, instant, distance));
            }
        }
    }

    /** {@code x - sin x}, by its series where the difference would cancel. */
    static double ellipticMinusSine(double x) {
        if (Math.abs(x) >= 0.5) {
            return x - StrictMath.sin(x);
        }
        double square = x * x;
        double term = x * square / 6;
        double sum = 0;
        for (int k = 1; k <= 14; k++) {
            sum += term;
            term *= -square / ((2 * k + 2) * (2 * k + 3));
        }
        return sum;
    }

    /** {@code sinh H - H} given {@code sinh H}; by series where the difference would cancel. */
    private static double sineHyperbolicMinus(double h, double sinh) {
        if (Math.abs(h) >= 0.5) {
            return sinh - h;
        }
        double square = h * h;
        double term = h * square / 6;
        double sum = 0;
        for (int k = 1; k <= 14; k++) {
            sum += term;
            term *= square / ((2 * k + 2) * (2 * k + 3));
        }
        return sum;
    }

    private static double asinh(double x) {
        double a = Math.abs(x);
        double r = StrictMath.log1p(a + a * a / (1 + Math.sqrt(1 + a * a)));
        return Math.copySign(r, x);
    }
}
