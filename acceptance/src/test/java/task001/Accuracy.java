package task001;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Exact error and invariant measurement plus the acceptance limits.
 *
 * <p>All measurements are done in BigDecimal on the exact values of the engine's binary64
 * outputs, so the measurement itself adds no rounding error worth mentioning (60 digits).
 *
 * <h2>Limits (see acceptance/README.md, "Tolerances", for the derivation)</h2>
 *
 * <ul>
 *   <li>Position: 0.01 m x F + 1e-14 R + 8 kappa_r, velocity: 1e-5 m/s x F + 1e-14 V + 8 kappa_v.
 *       F = clamp(N, 1, 100) for an ellipse spanning N periods, F = 1 for orbits without a
 *       period. R, V = max of initial and expected magnitudes. kappa is computed by the
 *       independent reference generator.
 *   <li>Energy drift |E_f - E_0| / (mu / min(|r0|, |r_f|)), r_f the returned position:
 *       1e-10 + 1e-14 (|v_ref|^2 min(|r0|, |r_ref|) / mu + 1) (contract, F1).
 *   <li>Angular momentum drift |h_f - h_0| / |h_0|: 1e-10 + 1e-14 |r_ref||v_ref| / |h_0|.
 * </ul>
 *
 * <p>Every allowance is computed from the inputs and the reference, never from the output
 * under test (contract P2). Contract revision b8754eddff35c9e1721250a4cdd5c6d5419f2cbf.
 */
public final class Accuracy {
    private Accuracy() {}

    public static final double U = 0x1p-53;
    static final MathContext MC = new MathContext(60);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    public static BigDecimal bd(double d) {
        return new BigDecimal(d);
    }

    public static double[] arr(Vector3 v) {
        return new double[] {v.x(), v.y(), v.z()};
    }

    static BigDecimal sq(double[] a) {
        BigDecimal s = BigDecimal.ZERO;
        for (double x : a) {
            BigDecimal b = bd(x);
            s = s.add(b.multiply(b));
        }
        return s;
    }

    public static BigDecimal norm(double[] a) {
        return sq(a).sqrt(MC);
    }

    /** Exact-to-60-digits specific orbital energy v^2/2 - mu/|r|. */
    public static BigDecimal energy(double[] r, double[] v, double mu) {
        return sq(v).divide(TWO).subtract(bd(mu).divide(norm(r), MC));
    }

    /** Eccentricity of the exact inputs, sqrt(1 + 2 E h^2 / mu^2) (0 where rounding makes it negative). */
    public static double eccentricity(double[] r, double[] v, double mu) {
        BigDecimal[] hv = h(r, v);
        BigDecimal h2 = hv[0].multiply(hv[0]).add(hv[1].multiply(hv[1])).add(hv[2].multiply(hv[2]));
        BigDecimal m = bd(mu);
        BigDecimal e2 = BigDecimal.ONE.add(TWO.multiply(energy(r, v, mu)).multiply(h2).divide(m.multiply(m), MC));
        return e2.signum() <= 0 ? 0 : e2.sqrt(MC).doubleValue();
    }

    /** Exact specific angular momentum r x v. */
    public static BigDecimal[] h(double[] r, double[] v) {
        BigDecimal x = bd(r[0]), y = bd(r[1]), z = bd(r[2]);
        BigDecimal a = bd(v[0]), b = bd(v[1]), c = bd(v[2]);
        return new BigDecimal[] {
            y.multiply(c).subtract(z.multiply(b)),
            z.multiply(a).subtract(x.multiply(c)),
            x.multiply(b).subtract(y.multiply(a))
        };
    }

    static double norm(BigDecimal[] a) {
        BigDecimal s = BigDecimal.ZERO;
        for (BigDecimal x : a) {
            s = s.add(x.multiply(x));
        }
        return s.sqrt(MC).doubleValue();
    }

    /** Euclidean distance between a binary64 vector and an exact vector. */
    public static double dist(double[] got, BigDecimal[] exp) {
        BigDecimal[] d = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            d[i] = bd(got[i]).subtract(exp[i]);
        }
        return norm(d);
    }

    public static double dist(double[] got, double[] exp) {
        return dist(got, new BigDecimal[] {bd(exp[0]), bd(exp[1]), bd(exp[2])});
    }

    public static double[] toDoubles(BigDecimal[] a) {
        return new double[] {a[0].doubleValue(), a[1].doubleValue(), a[2].doubleValue()};
    }

    /**
     * Energy and angular-momentum drift of an output state relative to the input state.
     * energySpec is the contract's measure, |dE| / (mu / min(|r0|, |r_f|)); energyAtR0 divides
     * by mu/|r0| instead (reported only).
     */
    public record Drift(double energySpec, double energyAtR0, double h) {}

    public static Drift drift(double[] r0, double[] v0, double[] rf, double[] vf, double mu) {
        BigDecimal e0 = energy(r0, v0, mu);
        BigDecimal ef = energy(rf, vf, mu);
        BigDecimal de = ef.subtract(e0).abs();
        BigDecimal r0n = norm(r0);
        BigDecimal rfn = norm(rf);
        double atR0 = de.multiply(r0n).divide(bd(mu), MC).doubleValue();
        double spec = de.multiply(r0n.min(rfn)).divide(bd(mu), MC).doubleValue();
        BigDecimal[] h0 = h(r0, v0);
        BigDecimal[] hf = h(rf, vf);
        BigDecimal[] dh = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            dh[i] = hf[i].subtract(h0[i]);
        }
        return new Drift(spec, atR0, norm(dh) / norm(h0));
    }

    /**
     * Agreed limits for one reference comparison. posKappa and velKappa are the 8 kappa parts
     * of pos and vel (the input-conditioning budget); the rest is the algorithmic budget.
     */
    public record Limits(double pos, double vel, double energy, double h, double posKappa, double velKappa) {
        Limits(double pos, double vel, double energy, double h) {
            this(pos, vel, energy, h, 0, 0);
        }

        Limits times(double k) {
            return new Limits(k * pos, k * vel, k * energy, k * h, k * posKappa, k * velKappa);
        }
    }

    public static Limits limits(Fixture f) {
        double factor = f.periodic() ? Math.min(Math.max(f.periods(), 1.0), 100.0) : 1.0;
        double[] rRef = toDoubles(f.r());
        double[] vRef = toDoubles(f.v());
        return limits(f.r0(), f.v0(), rRef, vRef, f.mu(), factor, f.kappaR(), f.kappaV());
    }

    public static Limits limits(double[] r0, double[] v0, double[] rRef, double[] vRef, double mu,
            double factor, double kappaR, double kappaV) {
        double r0n = norm(r0).doubleValue();
        double rfn = norm(rRef).doubleValue();
        double v0n = norm(v0).doubleValue();
        double vfn = norm(vRef).doubleValue();
        double pos = 0.01 * factor + 1e-14 * Math.max(r0n, rfn) + 8 * kappaR;
        double vel = 1e-5 * factor + 1e-14 * Math.max(v0n, vfn) + 8 * kappaV;
        double energy = 1e-10 + 1e-14 * (vfn * vfn * Math.min(r0n, rfn) / mu + 1);
        double h0 = norm(h(r0, v0));
        double h = 1e-10 + 1e-14 * rfn * vfn / h0;
        return new Limits(pos, vel, energy, h, 8 * kappaR, 8 * kappaV);
    }

    /** Measured errors of one result against an expected state. */
    public record Measured(double pos, double vel, Drift drift) {
        double worstRatio(Limits l) {
            return Math.max(Math.max(pos / l.pos(), vel / l.vel()), Math.max(drift.energySpec() / l.energy(), drift.h() / l.h()));
        }
    }

    public static Measured measure(double[] r0, double[] v0, double mu, StateVector out, BigDecimal[] rExp, BigDecimal[] vExp) {
        double[] rf = arr(out.position());
        double[] vf = arr(out.velocity());
        return new Measured(dist(rf, rExp), dist(vf, vExp), drift(r0, v0, rf, vf, mu));
    }

    /** Violations of the limits, empty if none. */
    public static List<String> violations(Measured m, Limits l) {
        List<String> v = new ArrayList<>();
        if (!(m.pos() <= l.pos())) {
            v.add(String.format("position error %.3e m > limit %.3e m", m.pos(), l.pos()));
        }
        if (!(m.vel() <= l.vel())) {
            v.add(String.format("velocity error %.3e m/s > limit %.3e m/s", m.vel(), l.vel()));
        }
        if (!(m.drift().energySpec() <= l.energy())) {
            v.add(String.format("energy drift |dE|/(mu/min(|r0|,|rf|)) %.3e > limit %.3e (|dE|/(mu/|r0|) = %.3e)",
                    m.drift().energySpec(), l.energy(), m.drift().energyAtR0()));
        }
        if (!(m.drift().h() <= l.h())) {
            v.add(String.format("angular-momentum drift %.3e > limit %.3e", m.drift().h(), l.h()));
        }
        return v;
    }

    public static boolean finite(StateVector s) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        return Double.isFinite(r.x()) && Double.isFinite(r.y()) && Double.isFinite(r.z())
                && Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }

    public static String describe(PropagationResult r) {
        if (r instanceof PropagationResult.Failure f) {
            return "Failure(" + f.reason() + ": " + f.message() + ")";
        }
        if (r instanceof PropagationResult.Success s) {
            return "Success(" + s.state() + ", elapsed=" + s.elapsedTime() + ")";
        }
        return String.valueOf(r);
    }
}
