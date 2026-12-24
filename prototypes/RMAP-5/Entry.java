/** Unpowered entry from lunar return and low orbit; powered lunar descent. Handover at 3 km. */
public final class Entry {
    static final double MU = 3.98600435507e14, R = 6371008.8, W = 7.292e-5;
    /** periapsis altitude hp (vacuum), apoapsis radius ra, mass/area beta = m/CdA */
    static String run(double hp, double ra, double beta) {
        double rp = R + hp, a = (rp + ra) / 2, r = R + 100e3, v = Math.sqrt(MU * (2 / r - 1 / a));
        double h = Math.sqrt(MU * 2 * rp * ra / (rp + ra)), vt = h / r, vr = -Math.sqrt(Math.max(0, v * v - vt * vt));
        Flight f = new Flight(MU, R, W, true); double m = 10e3, cda = m / beta;
        f.s = new double[] {0, r, vt, vr, m};
        double t100 = 0, above10 = 0;
        while (f.t < 4000) {
            f.step(.02, cda, new double[3]);
            double alt = f.alt();
            if (alt > 100e3 && f.ground()[0] > 0) {
                double ap = f.orbit()[0];
                return String.format("leaves the air again, apoapsis %s, peak %.1f g", ap > 1e90 ? "none (escapes)" : String.format("%.0f km", ap / 1e3), f.peakG);
            }
            if (alt <= 3000) { double[] g = f.ground();
                return String.format("3 km after %4.0f s, down %4.0f m/s, along %4.0f m/s, peak %5.1f g, %4.0f kPa", f.t, -g[0], g[1], f.peakG, f.peakQ / 1e3); }
        }
        return "still flying";
    }
    public static void main(String[] x) {
        for (double beta : new double[] {500, 2000, 8000}) {
            System.out.printf("From the Moon (apoapsis 384,400 km), m/CdA = %.0f kg/m2%n", beta);
            for (double hp : new double[] {90e3, 80e3, 70e3, 60e3, 50e3, 40e3, 30e3, 10e3, -50e3, -500e3, -6e6})
                System.out.printf("  periapsis %6.0f km: %s%n", hp / 1e3, run(hp, 384.4e6, beta));
        }
        System.out.println("From a 200 km orbit, m/CdA = 2000");
        for (double hp : new double[] {80e3, 50e3, 0, -200e3, -2000e3})
            System.out.printf("  periapsis %6.0f km: %s%n", hp / 1e3, run(hp, R + 200e3, 2000));
        // Lunar descent: from a 15 km periapsis, thrust straight against the velocity.
        double mu = 4.902800118e12, rm = 1737400;
        for (double acc : new double[] {3, 5, 10, 20}) {
            // bisect the start height so that the craft stops 50 m up
            double lo = 500, hi = 400e3; String out = "";
            for (int i = 0; i < 50; i++) {
                double h0 = (lo + hi) / 2; Flight f = new Flight(mu, rm, 2.65e-6, false);
                f.s = new double[] {0, rm + h0, Math.sqrt(mu / (rm + h0)), 0, 1}; StringBuilder b = new StringBuilder(); double[] marks = {5000, 3000, 1000, 500}; int k = 0; boolean crash = false;
                while (true) { double[] g = f.ground(); double sp = Math.hypot(g[0], g[1]);
                    while (k < 4 && f.alt() <= marks[k]) { b.append(String.format("  %.1f km: down %.0f along %.0f", marks[k] / 1e3, -g[0], g[1])); k++; }
                    if (f.alt() < 50) { crash = sp > 3; break; } if (sp < 2 ) break; if (f.t > 3000) break;
                    double r = Math.hypot(f.s[0], f.s[1]), ux = f.s[0] / r, uy = f.s[1] / r;
                    double tx = -(g[0] * ux + g[1] * uy) / sp * acc, ty = -(g[0] * uy - g[1] * ux) / sp * acc;
                    f.step(.05, 0, new double[] {tx, ty, 0}); }
                out = String.format("%.0f s, delta-v %.0f m/s;%s", f.t, f.dv, b); if (crash) lo = h0; else hi = h0; }
            System.out.printf("Moon, braking at %.0f m/s2 from orbit: %s%n", acc, out);
        }
    }
}
