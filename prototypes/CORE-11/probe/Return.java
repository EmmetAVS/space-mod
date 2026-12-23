import spacemod.orbit.*;

/** Ordinary orbits anchored far out: direct propagation, and the same motion restarted at periapsis. */
public class Return {
    static StateVector run(StateVector s, double mu, long t) {
        return ((PropagationResult.Success) Exact.propagate(s, mu, t)).state();
    }
    static void orbit(String name, double mu, double rp, double ra, double startR) {
        double e = (ra - rp) / (ra + rp), a = (ra + rp) / 2;
        double cos = (rp * (1 + e) / startR - 1) / e;
        double nu = -Math.acos(Math.max(-1, Math.min(1, cos)));
        double p = rp * (1 + e), v = Math.sqrt(mu / p);
        // A tilted plane, so that no component is trivially zero.
        double ci = Math.cos(0.5), si = Math.sin(0.5), cw = Math.cos(1.1), sw = Math.sin(1.1);
        double px = startR * Math.cos(nu), py = startR * Math.sin(nu), vx = -v * Math.sin(nu), vy = v * (e + Math.cos(nu));
        StateVector s = new StateVector(
                new Vector3(cw * px - sw * py, ci * (sw * px + cw * py), si * (sw * px + cw * py)),
                new Vector3(cw * vx - sw * vy, ci * (sw * vx + cw * vy), si * (sw * vx + cw * vy)));
        double E = 2 * Math.atan(Math.sqrt((1 - e) / (1 + e)) * Math.tan(Math.abs(nu) / 2));
        long tp = Math.round(1e6 * Math.sqrt(a * a * a / mu) * (E - e * Math.sin(E)));
        System.out.printf("%s: periapsis %.3g m, start %.3g m, periapsis after %.2f days%n", name, rp, startR, tp / 8.64e10);
        StateVector peri = run(s, mu, tp);
        for (long off : new long[] {-36_000_000_000L, -3_600_000_000L, -600_000_000L, -60_000_000L, 0, 60_000_000L, 3_600_000_000L}) {
            long base = tp + off;
            if (base < 3000) continue;
            double direct = 0, routed = 0, gap = 0, d = 0;
            for (int i = 0; i < 2000; i++) {
                long t = base + i * 997L - 1_000_000;
                if (t < 2) continue;
                Vector3[] q = new Vector3[3], w = new Vector3[3];
                for (int k = 0; k < 3; k++) {
                    q[k] = run(s, mu, t - 1 + k).position();
                    w[k] = run(peri, mu, t - 1 + k - tp).position();
                }
                d = q[1].norm();
                direct = Math.max(direct, q[2].minus(q[1]).minus(q[1].minus(q[0])).norm() / (Probe.EPS * d));
                routed = Math.max(routed, w[2].minus(w[1]).minus(w[1].minus(w[0])).norm() / (Probe.EPS * d));
                gap = Math.max(gap, q[1].minus(w[1]).norm() / (Probe.EPS * d));
            }
            System.out.printf("   t-tp=%8.0f s  r=%9.3g  J direct=%7.0f  J via periapsis=%5.0f  gap between the two=%8.0f%n",
                    off / 1e6, d, direct, routed, gap);
        }
    }
    public static void main(String[] args) {
        Exact.remainder = args.length == 0;
        orbit("Return from lunar distance", Probe.MU_E, 6.571e6, 3.844e8, 3.8e8);
        orbit("Geostationary transfer     ", Probe.MU_E, 6.771e6, 4.2164e7, 4.2e7);
        orbit("High lunar orbit           ", Probe.MU_M, 1.838e6, 6.0e7, 5.9e7);
        orbit("Comet-like solar orbit     ", Probe.MU_S, 5.0e10, 5.0e11, 4.9e11);
    }
}
