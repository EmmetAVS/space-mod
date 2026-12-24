package core13;

/** CORE-01's accuracy targets, measured in double-double arithmetic against {@link Ref}. */
final class Limits {
    private Limits() {}

    private static double distance(DD[] a, DD[] b) {
        DD sum = DD.ZERO;
        for (int i = 0; i < 3; i++) {
            sum = sum.add(a[i].sub(b[i]).sq());
        }
        return Math.sqrt(sum.hi());
    }

    private static double size(DD[] a) {
        return Ref.norm(a).hi();
    }

    /**
     * The largest of the four errors divided by its limit. The conditioning allowance only lowers
     * a ratio and costs eight references, so below {@code enough} the ratio without it is returned.
     */
    static double worst(double[] s, double mu, double dt, double[] out, double enough) {
        for (double x : out) {
            if (!Double.isFinite(x)) {
                return Double.POSITIVE_INFINITY;
            }
        }
        Ref.Conic c = Ref.conic(s, mu);
        Ref.State ref = Ref.propagate(s, mu, DD.of(dt), c);
        DD[] r0 = Ref.dd(s, 0);
        DD[] v0 = Ref.dd(s, 3);
        DD[] rf = Ref.dd(out, 0);
        DD[] vf = Ref.dd(out, 3);
        double r0n = c.r0().hi();
        double refR = size(ref.r());
        double refV = size(ref.v());
        double factor = c.alpha().hi() > 0 ? Math.min(Math.max(Math.abs(dt) / c.period().hi(), 1), 100) : 1;
        double position = distance(rf, ref.r());
        double velocity = distance(vf, ref.v());
        double posLimit = 0.01 * factor + 1e-14 * Math.max(r0n, refR);
        double velLimit = 1e-5 * factor + 1e-14 * Math.max(size(v0), refV);
        if (position > enough * posLimit || velocity > enough * velLimit) {
            double kappaPos = 0;
            double kappaVel = 0;
            for (int i = 0; i < 8; i++) {
                double[] p = s.clone();
                double m = mu;
                double t = dt;
                if (i < 6) {
                    p[i] = Math.nextUp(p[i]);
                } else if (i == 6) {
                    m = Math.nextUp(m);
                } else {
                    t = Math.nextUp(t);
                }
                Ref.State other = Ref.propagate(p, m, t);
                kappaPos = Math.max(kappaPos, distance(other.r(), ref.r()));
                kappaVel = Math.max(kappaVel, distance(other.v(), ref.v()));
            }
            posLimit += 8 * kappaPos;
            velLimit += 8 * kappaVel;
        }
        DD m = DD.of(mu);
        DD e0 = Ref.dot(v0, v0).mul(0.5).sub(m.div(c.r0()));
        DD rfn = Ref.norm(rf);
        DD ef = Ref.dot(vf, vf).mul(0.5).sub(m.div(rfn));
        double energy = Math.abs(ef.sub(e0).hi()) * Math.min(r0n, rfn.hi()) / mu;
        double energyLimit = 1e-10 + 1e-14 * (refV * refV * Math.min(r0n, refR) / mu + 1);
        DD[] h0 = Ref.cross(r0, v0);
        double momentum = distance(Ref.cross(rf, vf), h0) / size(h0);
        double momentumLimit = 1e-10 + 1e-14 * refR * refV / size(h0);
        double result = Math.max(Math.max(position / posLimit, velocity / velLimit),
            Math.max(energy / energyLimit, momentum / momentumLimit));
        return Double.isNaN(result) ? Double.POSITIVE_INFINITY : result;
    }
}
