package spacemod.orbit;

/** PROTOTYPE (CORE-11 planning): propagate by hi + lo seconds, the remainder to first order. */
public final class Exact {
    private static final KeplerPropagator KEPLER = new KeplerPropagator();
    public static boolean remainder = true;

    /** {hi, lo}: hi + lo = micros / 1e6 far below a unit in the last place of hi. */
    public static double[] split(long micros) {
        if (Math.abs(micros) <= (1L << 53)) {
            double hi = micros / 1e6;
            return new double[] {hi, Math.fma(-hi, 1e6, micros) / 1e6};
        }
        double whole = micros / 1_000_000;
        double f = (micros % 1_000_000) / 1e6;
        double hi = whole + f;
        return new double[] {hi, f - (hi - whole)};
    }

    public static PropagationResult propagate(StateVector from, double mu, long micros) {
        double[] s = split(micros);
        return propagate(from, mu, s[0], s[1]);
    }

    public static PropagationResult propagate(StateVector from, double mu, double hi, double lo) {
        PropagationResult result = KEPLER.propagate(from, mu, hi);
        if (!remainder || lo == 0 || !(result instanceof PropagationResult.Success ok)) return result;
        return new PropagationResult.Success(shift(ok.state(), mu, lo), ok.elapsedTime(), ok.diagnostics());
    }

    public static StateVector shift(StateVector s, double mu, double lo) {
        Vector3 r = s.position(), v = s.velocity();
        double d = r.norm();
        double g = -mu / (d * d * d);
        return new StateVector(
                new Vector3(Math.fma(v.x(), lo, r.x()), Math.fma(v.y(), lo, r.y()), Math.fma(v.z(), lo, r.z())),
                new Vector3(Math.fma(g * r.x(), lo, v.x()), Math.fma(g * r.y(), lo, v.y()), Math.fma(g * r.z(), lo, v.z())));
    }
}
