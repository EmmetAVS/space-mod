import java.util.*;

/** Launch to a 200 km circular orbit: how fast, how far downrange and how long, by handover height. */
public final class Ascent {
    static final double[] H = {500, 1000, 2000, 3000, 5000, 10e3, 20e3, 50e3, 100e3};
    record Run(double dv, double burn, double total, double q, double[][] at) {}

    /** Two stages with equal delta-v split roughly 40/60, gravity turn after a small kick. */
    static Run fly(boolean earth, double twr, double ve1, double ve2, double kick, double m0, double target) {
        double mu = earth ? 3.98600435507e14 : 4.902800118e12, R = earth ? 6371008.8 : 1737400;
        double spin = earth ? 7.292e-5 : 2.65e-6, g0 = mu / R / R;
        Flight f = new Flight(mu, R, spin, earth);
        f.s = new double[] {0, R, spin * R, 0, m0};
        double T1 = twr * m0 * g0, m1 = m0 * Math.exp(-3600 / ve1), dt = .05, burn = 0;
        double cda = .4 * .02 * Math.pow(m0, 2 / 3.) ;
        double[][] at = new double[H.length][]; int k = 0; boolean kicked = false;
        while (f.t < 3000) {
            double[] g = f.ground(); double h = f.alt(), sp = Math.hypot(g[0], g[1]);
            if (h < -1) return null;
            while (k < H.length && h >= H[k]) at[k++] = new double[] {f.t, g[0], g[1], Math.atan2(f.s[0], f.s[1]) * R - spin * R * f.t};
            if (f.orbit()[0] >= target) break;
            boolean first = !earth || f.s[4] > m1;
            double T = first ? T1 : 1.0 * m1 * g0, ve = first ? ve1 : ve2;
            T = Math.min(T, 4 * 9.80665 * f.s[4]);
            double r = Math.hypot(f.s[0], f.s[1]), ux = f.s[0] / r, uy = f.s[1] / r, angle;
            double vk = earth ? 60 : 30;
            if (sp < vk) angle = 0;
            else if (sp < vk * 1.5 && !kicked) { angle = kick; }
            else { kicked = true; angle = Math.atan2(g[1], g[0]); 
                // hold the nose up while the orbit is still short of the target and the path is falling
                if (g[0] < 0) angle = Math.toRadians(60); }
            double c = Math.cos(angle), sn = Math.sin(angle);
            f.step(dt, cda, new double[] {T * (c * ux + sn * uy), T * (c * uy - sn * ux), T / ve});
            burn += dt;
            if (f.s[4] < m0 / 60) return null;
        }
        double[] o = f.orbit();
        if (o[0] < target * .99 || o[0] > 1e90) return null;
        // coast to apoapsis (drag on), then circularise in one go
        while (f.ground()[0] > 0 && f.t < 6000) f.step(.1, cda, new double[3]);
        double r = Math.hypot(f.s[0], f.s[1]), v = Math.hypot(f.s[2], f.s[3]), need = Math.sqrt(mu / r) - v;
        if (f.alt() < target * .8) return null;
        return new Run(f.dv + need, burn, f.t + need / (2 * g0), f.peakQ, at);
    }
    public static void main(String[] a) {
        for (int c = 0; c < 7; c++) {
            boolean earth = c < 5;
            double twr = new double[] {1.3, 1.5, 2, 2, 3, 2, 4}[c], m0 = c == 3 ? 30e3 : earth ? 500e3 : 15e3;
            double target = earth ? 200e3 : 50e3; Run best = null; double bk = 0;
            for (double k = .2; k < 60; k += .1) {
                Run r = fly(earth, twr, earth ? 3000 : 4400, 4400, Math.toRadians(k), m0, target);
                if (r != null && (best == null || r.dv < best.dv)) { best = r; bk = k; }
            }
            System.out.printf("%s, start thrust/weight %.1f, %.0f t: ", earth ? "Earth" : "Moon", twr, m0 / 1e3);
            if (best == null) { System.out.println("no solution"); continue; }
            System.out.printf("best kick %.1f deg, delta-v %.0f m/s, burning %.0f s, in orbit after %.0f s, peak pressure %.0f kPa%n",
                    bk, best.dv, best.burn, best.total, best.q / 1e3);
            for (int i = 0; i < H.length; i++) if (best.at[i] != null)
                System.out.printf("   %6.1f km: %5.0f s, up %5.0f m/s, along %5.0f m/s, downrange %7.2f km%n", H[i] / 1e3, best.at[i][0], best.at[i][1], best.at[i][2], best.at[i][3] / 1e3);
        }
    }
}
