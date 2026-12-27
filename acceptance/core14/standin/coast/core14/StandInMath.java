package core14;

import java.math.BigInteger;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;
import spacemod.orbit.FailureReason;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The rounded reference as an engine, and wrong engines that the suite must reject
 * ({@code -Dcore14.standin=...}): each does what a plausible mistake would do.
 */
public final class StandInMath {
    private static final String MODE = System.getProperty("core14.standin", "exact");

    private final AstroState anchor;
    private final double mu;
    private final FailureReason invalid;
    private final Orbit orbit;
    private final boolean supported;
    private static final KeplerPropagator PROPAGATOR = new KeplerPropagator();
    /** In 2^-64 microseconds, for {@code quick}. */
    private final BigInteger period;
    private final double turn;
    private final double lasted;
    private final double lasts;
    private final Big before;
    private final Big after;

    public StandInMath(AstroState anchor, double mu) {
        this.anchor = anchor;
        this.mu = mu;
        double[] s = Paths.six(anchor.state());
        boolean ok = Double.isFinite(mu) && mu > 0 && !(s[0] == 0 && s[1] == 0 && s[2] == 0);
        for (double x : s) {
            ok &= Double.isFinite(x);
        }
        Orbit o = ok ? new Orbit(s, mu) : null;
        invalid = o == null ? FailureReason.INVALID_INPUT : o.radial ? FailureReason.UNSUPPORTED_RADIAL : null;
        orbit = invalid == null ? o : null;
        supported = orbit != null && orbit.supported(0) >= 0;
        period = orbit == null || orbit.period == null || !(orbit.period.value() < 1e20) ? null
            : orbit.period.mul(1_000_000).shift(64).rint();
        before = orbit == null ? null : orbit.tooClose(-1);
        after = orbit == null ? null : orbit.tooClose(1);
        turn = period == null ? 0 : orbit.period.value();
        lasted = before == null ? Double.POSITIVE_INFINITY : -before.value();
        lasts = after == null ? Double.POSITIVE_INFINITY : after.value();
    }

    public CoastResult at(long t) {
        if (t == anchor.t()) {
            return new CoastResult.Success(anchor, supported);
        }
        if (invalid != null) {
            return new CoastResult.Failure(invalid, invalid.name());
        }
        BigInteger micros = BigInteger.valueOf(t).subtract(BigInteger.valueOf(anchor.t()));
        if (MODE.equals("quick")) {
            CoastResult r = quick(t, micros);
            if (r != null) {
                return r;
            }
        }
        if (MODE.equals("wrap")) {
            micros = BigInteger.valueOf(t - anchor.t());
        }
        Big seconds = Orbit.seconds(micros);
        boolean flag = supported;
        switch (MODE) {
            case "hops" -> {
                if (Math.abs(micros.doubleValue()) < 1e15) {     // some 400 hops
                    return HopCoast.stateAt(anchor, mu, t);
                }
            }
            case "period" -> {                  // whole periods removed, with the period a double
                if (orbit.period != null) {
                    double p = orbit.period.value();
                    seconds = seconds.sub(Big.of(p).mul(Big.of(seconds.div(Big.of(p)).rint())));
                }
            }
            case "seconds" -> seconds = Big.of(seconds.value());
            case "flag30" -> flag &= micros.abs().doubleValue() <= 2.592e12;
            default -> { }
        }
        Big limit = micros.signum() > 0 ? after : before;
        if (MODE.equals("late")) {
            limit = limit == null ? null : limit.add(Big.of(micros.signum() * 0.002));
        }
        if (limit != null && seconds.sub(limit).signum() * micros.signum() > 0) {
            return new CoastResult.Failure(FailureReason.UNSUPPORTED_MIN_DISTANCE, "too close");
        }
        double[] x;
        try {
            x = orbit.after(seconds).doubles();
        } catch (IllegalStateException e) {     // far outside any supported coast
            return new CoastResult.Failure(FailureReason.SOLVER_NOT_CONVERGED, e.getMessage());
        }
        if (MODE.equals("rough")) {             // 4096 eps on every third microsecond
            x[0] += t % 3 == 0 ? 4096 * 0x1p-53 * orbit.r0.value() : 0;
        }
        for (double c : x) {
            if (!Double.isFinite(c)) {
                return new CoastResult.Failure(FailureReason.NUMERICAL_FAILURE, "overflow");
            }
        }
        return new CoastResult.Success(new AstroState(anchor.body(), t,
            new StateVector(new Vector3(x[0], x[1], x[2]), new Vector3(x[3], x[4], x[5]))), flag);
    }

    /**
     * Whole periods removed exactly, the rest by CORE-01's propagator: fast enough for CORE-07's
     * searches. Null within a second of an instant where the coast ends, or where the propagator fails.
     */
    private CoastResult quick(long t, BigInteger micros) {
        double seconds = micros.doubleValue() * 1e-6;
        if (Math.abs(seconds) > (seconds > 0 ? lasts : lasted) - 1) {
            return null;
        }
        if (period != null && Math.abs(seconds) > turn / 2) {
            long k = Math.round(seconds / turn);
            seconds = micros.shiftLeft(64).subtract(period.multiply(BigInteger.valueOf(k))).doubleValue() * 0x1p-64 * 1e-6;
        }
        return PROPAGATOR.propagate(anchor.state(), mu, seconds) instanceof PropagationResult.Success s
            ? new CoastResult.Success(new AstroState(anchor.body(), t, s.state()), supported) : null;
    }
}
