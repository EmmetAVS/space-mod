package core11;

import java.math.BigDecimal;
import java.math.MathContext;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-01's accuracy table (position, velocity, energy drift, angular-momentum drift), with the
 * reference from {@link Ref} and allowances taken from the reference only.
 */
final class Limits {
    private Limits() {}

    private static final MathContext MC = new MathContext(40);

    static double distance(Vector3 got, DD[] expected) {
        double[] g = C.arr(got);
        DD sum = DD.ZERO;
        for (int i = 0; i < 3; i++) {
            sum = sum.add(expected[i].sub(g[i]).sq());
        }
        return sum.sqrt().value();
    }

    private static double difference(DD[] a, DD[] b) {
        DD sum = DD.ZERO;
        for (int i = 0; i < 3; i++) {
            sum = sum.add(a[i].sub(b[i]).sq());
        }
        return sum.sqrt().value();
    }

    private static BigDecimal[] bd(double[] a) {
        return new BigDecimal[] {new BigDecimal(a[0]), new BigDecimal(a[1]), new BigDecimal(a[2])};
    }

    private static BigDecimal square(BigDecimal[] a) {
        return a[0].multiply(a[0]).add(a[1].multiply(a[1])).add(a[2].multiply(a[2]));
    }

    private static BigDecimal[] cross(BigDecimal[] a, BigDecimal[] b) {
        return new BigDecimal[] {
            a[1].multiply(b[2]).subtract(a[2].multiply(b[1])),
            a[2].multiply(b[0]).subtract(a[0].multiply(b[2])),
            a[0].multiply(b[1]).subtract(a[1].multiply(b[0]))};
    }

    /**
     * The largest error divided by its limit: position and velocity, and with {@code drifts} also
     * the energy and angular-momentum drifts.
     */
    static double worst(double[] r0, double[] v0, double mu, DD dt, StateVector out, boolean drifts) {
        Ref.State ref = Ref.propagate(r0, v0, mu, dt);
        double[] rf = C.arr(out.position());
        double[] vf = C.arr(out.velocity());
        double[] rr = C.a(ref.r()[0].value(), ref.r()[1].value(), ref.r()[2].value());
        double[] vr = C.a(ref.v()[0].value(), ref.v()[1].value(), ref.v()[2].value());
        C.Elements el = C.elements(r0, v0, mu);
        double revolutions = Math.abs(dt.value()) / el.period();
        double factor = el.alpha() > 0 ? Math.min(Math.max(revolutions, 1), 100) : 1;
        double bigR = Math.max(C.norm(r0), C.norm(rr));
        double bigV = Math.max(C.norm(v0), C.norm(vr));
        double position = distance(out.position(), ref.r());
        double velocity = distance(out.velocity(), ref.v());
        double posLimit = 0.01 * factor + 1e-14 * bigR;
        double velLimit = 1e-5 * factor + 1e-14 * bigV;
        if (position > posLimit || velocity > velLimit) {
            // Only now is the conditioning allowance worth its eight extra references.
            double kappaPos = 0;
            double kappaVel = 0;
            for (int i = 0; i < 8; i++) {
                double[] r = r0.clone();
                double[] v = v0.clone();
                double m = mu;
                DD t = dt;
                if (i < 3) {
                    r[i] = Math.nextUp(r[i]);
                } else if (i < 6) {
                    v[i - 3] = Math.nextUp(v[i - 3]);
                } else if (i == 6) {
                    m = Math.nextUp(m);
                } else {
                    t = dt.add(Math.ulp(dt.hi()));
                }
                Ref.State other = Ref.propagate(r, v, m, t);
                kappaPos = Math.max(kappaPos, difference(other.r(), ref.r()));
                kappaVel = Math.max(kappaVel, difference(other.v(), ref.v()));
            }
            posLimit += 8 * kappaPos;
            velLimit += 8 * kappaVel;
        }
        double state = Math.max(position / posLimit, velocity / velLimit);
        if (!drifts) {
            return state;
        }
        BigDecimal m = new BigDecimal(mu);
        BigDecimal two = BigDecimal.valueOf(2);
        BigDecimal e0 = square(bd(v0)).divide(two).subtract(m.divide(square(bd(r0)).sqrt(MC), MC));
        BigDecimal ef = square(bd(vf)).divide(two).subtract(m.divide(square(bd(rf)).sqrt(MC), MC));
        double energy = ef.subtract(e0).abs().doubleValue() * Math.min(C.norm(r0), C.norm(rf)) / mu;
        double energyLimit = 1e-10 + 1e-14 * (C.dot(vr, vr) * Math.min(C.norm(r0), C.norm(rr)) / mu + 1);
        BigDecimal[] h0 = cross(bd(r0), bd(v0));
        BigDecimal[] hf = cross(bd(rf), bd(vf));
        BigDecimal[] dh = {hf[0].subtract(h0[0]), hf[1].subtract(h0[1]), hf[2].subtract(h0[2])};
        double h0n = square(h0).sqrt(MC).doubleValue();
        double momentum = square(dh).sqrt(MC).doubleValue() / h0n;
        double momentumLimit = 1e-10 + 1e-14 * C.norm(rr) * C.norm(vr) / h0n;
        return Math.max(state, Math.max(energy / energyLimit, momentum / momentumLimit));
    }
}
