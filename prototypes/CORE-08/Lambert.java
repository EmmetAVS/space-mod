package proto;

import spacemod.orbit.Vector3;

/** Lambert's problem after Izzo (2015): Householder iterations on x, for 0 or more revolutions. */
final class Lambert {
    record Leg(Vector3 v1, Vector3 v2) {}

    /**
     * @param normal the travel is anticlockwise about it, and it fixes the plane if r1 and r2 do not
     * @param n whole revolutions
     * @param high for n > 0, which of the two solutions; ignored for n = 0
     */
    static Leg solve(double mu, Vector3 r1, Vector3 r2, double seconds, Vector3 normal, int n, boolean high) {
        double a = r1.norm(), b = r2.norm();
        Vector3 i1 = r1.scale(1 / a), i2 = r2.scale(1 / b);
        Vector3 across = i1.cross(i2);
        double sin = across.norm();
        Vector3 h;
        boolean longWay;
        if (sin < 1e-9) {
            h = normal.minus(i1.scale(normal.dot(i1)));
            h = h.scale(1 / h.norm());
            longWay = i1.dot(i2) > 0;        // 0 or 360 degrees: treated as the end of a full turn
        } else {
            longWay = across.dot(normal) < 0;
            h = across.scale((longWay ? -1 : 1) / sin);
        }
        double c = r2.minus(r1).norm(), s = (a + b + c) / 2;
        double l = Math.sqrt(Math.max(0, 1 - c / s));
        if (longWay) l = -l;
        double t = Math.sqrt(2 * mu / (s * s * s)) * seconds;
        double x = root(l, t, n, high);
        if (Double.isNaN(x)) return null;
        double y = Math.sqrt(1 - l * l * (1 - x * x));
        double g = Math.sqrt(mu * s / 2), rho = c > 0 ? (a - b) / c : 0;
        double sigma = Math.sqrt(Math.max(0, 1 - rho * rho));
        double vr1 = g * ((l * y - x) - rho * (l * y + x)) / a;
        double vr2 = -g * ((l * y - x) + rho * (l * y + x)) / b;
        double vt = g * sigma * (y + l * x);
        return new Leg(i1.scale(vr1).plus(h.cross(i1).scale(vt / a)),
                i2.scale(vr2).plus(h.cross(i2).scale(vt / b)));
    }

    static double root(double l, double t, int n, boolean high) {
        double l3 = l * l * l;
        double t00 = Math.acos(l) + l * Math.sqrt(1 - l * l);
        double x;
        if (n == 0) {
            double t1 = 2.0 / 3 * (1 - l3);
            if (t >= t00) x = Math.pow(t00 / t, 2.0 / 3) - 1;
            else if (t < t1) x = 2.5 * (t1 * (t1 - t)) / (t * (1 - l3 * l * l)) + 1;
            else x = Math.pow(t00 / t, Math.log(2) / Math.log(t00 / t1)) - 1;
        } else {
            if (t < n * Math.PI) return Double.NaN;
            if (t < t00 + n * Math.PI) {
                // The shortest time with n revolutions, by Halley's method on dT/dx.
                double m = 0, tm = t00 + n * Math.PI;
                for (int i = 0; i < 20; i++) {
                    double[] d = derivatives(l, m, tm);
                    double next = m - d[0] * d[1] / (d[1] * d[1] - d[0] * d[2] / 2);
                    if (!(next > -1 && next < 1)) next = m / 2;
                    double change = Math.abs(next - m);
                    m = next;
                    tm = time(l, m, n);
                    if (change < 1e-13) break;
                }
                if (t < tm) return Double.NaN;
            }
            double p = high ? Math.pow((n * Math.PI + Math.PI) / (8 * t), 2.0 / 3)
                    : Math.pow(8 * t / (n * Math.PI), 2.0 / 3);
            x = (p - 1) / (p + 1);
        }
        for (int i = 0; i < 25; i++) {
            double f = time(l, x, n) - t;
            double[] d = derivatives(l, x, f + t);
            double step = f * (d[0] * d[0] - f * d[1] / 2)
                    / (d[0] * (d[0] * d[0] - f * d[1]) + d[2] * f * f / 6);
            if (Double.isNaN(step)) return Double.NaN;
            double next = x - step;
            if (next <= -1) next = (x - 1) / 2;
            if (n > 0 && next >= 1) next = (x + 1) / 2;
            boolean done = Math.abs(next - x) < 1e-14;
            x = next;
            if (done) break;
        }
        return Math.abs(time(l, x, n) - t) <= 1e-9 * t ? x : Double.NaN;
    }

    static double time(double l, double x, int n) {
        double u = 1 - x * x;
        double y = Math.sqrt(1 - l * l * u);
        if (n == 0 && Math.abs(x - 1) < 0.2) {     // near-parabolic: Battin's series
            double eta = y - l * x, s1 = (1 - l - x * eta) / 2;
            double q = 1, term = 1;
            for (int j = 0; j < 200; j++) {
                term *= (3 + j) * (1.0 + j) / ((2.5 + j) * (j + 1)) * s1;
                double before = q;
                q += term;
                if (q == before) break;
            }
            q *= 4.0 / 3;
            return (eta * eta * eta * q + 4 * l * eta) / 2;
        }
        double psi;
        if (x <= 1) psi = Math.atan2((y - x * l) * Math.sqrt(u), x * y + l * u);
        else {
            double z = (y - x * l) * Math.sqrt(-u);
            psi = Math.log(z + Math.sqrt(z * z + 1));
        }
        return ((psi + n * Math.PI) / Math.sqrt(Math.abs(u)) - x + l * y) / u;
    }

    static double[] derivatives(double l, double x, double t) {
        double u = 1 - x * x, l2 = l * l, l3 = l2 * l;
        double y = Math.sqrt(1 - l2 * u), y3 = y * y * y;
        double a = (3 * t * x - 2 + 2 * l3 * x / y) / u;
        double b = (3 * t + 5 * x * a + 2 * (1 - l2) * l3 / y3) / u;
        double c = (7 * x * b + 8 * a - 6 * (1 - l2) * l2 * l3 * x / (y3 * y * y)) / u;
        return new double[] {a, b, c};
    }
}
