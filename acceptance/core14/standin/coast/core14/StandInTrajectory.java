package core14;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import spacemod.frames.AstroState;

/** Bounds and apsides from the reference, for the stand-in KeplerCoast. */
public final class StandInTrajectory {
    public record Apsis(boolean low, long instant, double distance) {}

    private final long start;
    private final Orbit o;

    private StandInTrajectory(long start, Orbit o) {
        this.start = start;
        this.o = o;
    }

    public static StandInTrajectory of(AstroState anchor, double mu) {
        double[] s = Paths.six(anchor.state());
        boolean ok = s[0] != 0 || s[1] != 0 || s[2] != 0;
        Orbit o = ok ? new Orbit(s, mu) : null;
        return new StandInTrajectory(anchor.t(), o == null || o.radial ? null : o);
    }

    private Big seconds(long t) {
        return Orbit.seconds(BigInteger.valueOf(t).subtract(BigInteger.valueOf(start)));
    }

    /** The k-th periapsis at or after {@code from}, in seconds from the anchor. */
    private Big next(Big from) {
        Big t = o.periapsis(0);
        if (o.period != null) {
            t = t.add(o.period.mul(Big.of(from.sub(t).div(o.period).rint())));
            if (t.compareTo(from) < 0) {
                t = t.add(o.period);
            }
        }
        return t;
    }

    public double[] shell(long from, long to) {
        if (o == null) {                // a radial anchor has a state only at its own instant
            throw new IllegalStateException();
        }
        double a = o.after(seconds(from)).distance().value();
        double b = o.after(seconds(to)).distance().value();
        Big t = next(seconds(from));
        boolean through = t.compareTo(seconds(from)) >= 0 && t.compareTo(seconds(to)) <= 0;
        return new double[] {through ? o.q.value() : Math.min(a, b),
            o.period != null ? o.apoapsis().value() : Math.max(a, b)};
    }

    public List<Apsis> apsides(long from, long to) {
        List<Apsis> out = new ArrayList<>();
        if (o == null || o.e.compareTo(Big.of(new java.math.BigDecimal("1e-3"))) < 0) {
            return out;
        }
        Big end = seconds(to).add(Big.of(1e-6));     // rounding decides, below
        Big close = o.tooClose(1);
        if (close != null && close.compareTo(seconds(to)) < 0) {
            end = close;
        }
        Big step = o.period == null ? null : o.period.shift(-1);
        Big t = next(seconds(from));
        boolean low = true;
        if (step != null) {
            t = t.sub(step);
            low = false;
        }
        for (; t.compareTo(end) <= 0; t = t.add(step), low = !low) {
            BigInteger at = t.mul(1_000_000).rint().add(BigInteger.valueOf(start));
            if (at.bitLength() < 64 && at.longValueExact() > from && at.longValueExact() <= to) {
                out.add(new Apsis(low, at.longValueExact(), (low ? o.q : o.apoapsis()).value()));
            }
            if (step == null) {
                break;
            }
        }
        return out;
    }
}
