/**
 * Planar flight with inverse-square gravity, a co-rotating atmosphere, drag and thrust (RK4).
 * x is horizontal (inertial), y is up at the start; the body's centre is the origin.
 */
final class Flight {
    final double mu, R, spin; final boolean air;
    double[] s; // x y vx vy m
    double t, dv, peakQ, peakG;
    Flight(double mu, double R, double spin, boolean air) { this.mu = mu; this.R = R; this.spin = spin; this.air = air; }

    /** Density, kg/m3: US Standard Atmosphere 1976 values every 10 km, log-interpolated; zero above 100 km. */
    static final double[] RHO = {1.225, .41351, .088910, .018410, .0039957, .0010269, 3.0968e-4, 8.2829e-5, 1.8458e-5, 3.416e-6, 5.604e-7};
    static double rho(double h) {
        if (h >= 100e3) return 0;
        if (h < 0) h = 0;
        int i = (int) (h / 1e4); double f = h / 1e4 - i;
        return Math.exp(Math.log(RHO[i]) * (1 - f) + Math.log(RHO[i + 1]) * f);
    }
    double alt() { return Math.hypot(s[0], s[1]) - R; }
    /** Velocity relative to the turning body: {up, along}. */
    double[] ground() {
        double r = Math.hypot(s[0], s[1]), ux = s[0] / r, uy = s[1] / r;
        double up = s[2] * ux + s[3] * uy, along = s[2] * uy - s[3] * ux;
        return new double[] {up, along - spin * r};
    }
    interface Steer { double[] thrust(Flight f); } // force vector N and mass flow kg/s

    void step(double dt, double cda, double[] th) {
        double[] a = f(s, cda, th), b = f(add(s, a, dt / 2), cda, th), c = f(add(s, b, dt / 2), cda, th), d = f(add(s, c, dt), cda, th);
        double[] n = s.clone();
        for (int i = 0; i < 5; i++) n[i] += dt / 6 * (a[i] + 2 * b[i] + 2 * c[i] + d[i]);
        dv += Math.hypot(th[0], th[1]) / s[4] * dt;
        s = n; t += dt;
        if (air) {
            double[] g = ground(); double q = .5 * rho(alt()) * (g[0] * g[0] + g[1] * g[1]);
            peakQ = Math.max(peakQ, q); peakG = Math.max(peakG, q * cda / s[4] / 9.80665);
        }
    }
    private static double[] add(double[] s, double[] d, double k) { double[] n = s.clone(); for (int i = 0; i < 5; i++) n[i] += k * d[i]; return n; }
    private double[] f(double[] s, double cda, double[] th) {
        double r = Math.hypot(s[0], s[1]), g = -mu / (r * r * r), ax = g * s[0] + th[0] / s[4], ay = g * s[1] + th[1] / s[4];
        if (air) {
            double p = rho(r - R);
            if (p > 0) {
                double wx = s[2] - spin * s[1], wy = s[3] + spin * s[0], w = Math.hypot(wx, wy), k = .5 * p * w * cda / s[4];
                ax -= k * wx; ay -= k * wy;
            }
        }
        return new double[] {s[2], s[3], ax, ay, -th[2]};
    }
    /** apoapsis altitude, periapsis altitude; apoapsis infinite on escape. */
    double[] orbit() {
        double r = Math.hypot(s[0], s[1]), v2 = s[2] * s[2] + s[3] * s[3], h = s[0] * s[3] - s[1] * s[2], en = v2 / 2 - mu / r;
        double e = Math.sqrt(Math.max(0, 1 + 2 * en * h * h / mu / mu));
        return new double[] {en < 0 ? h * h / mu / (1 - e) - R : 1e99, h * h / mu / (1 + e) - R};
    }
}
