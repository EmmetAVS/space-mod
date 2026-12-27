package proto;

import java.util.List;
import spacemod.flight.*;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/**
 * Fits one finite burn to an impulsive manoeuvre: six unknowns (start, throttle, two of direction,
 * two of turn rate) so that at the burn's end the craft is on the coast that follows the impulse.
 */
final class BurnFit {
    record Fit(Burn burn, double position, double velocity, double propellant, int evaluations,
            String failure) {}

    final double mu;
    final Propulsion engine;
    final FlightState before;      // any state on the arc before the burn
    final Coast wanted;            // the arc after the impulse
    final long node;
    final Vector3 u, e1, e2;
    final double dv;
    /** Change of the final speed for a relative change of the throttle: the last of the burn moves the least mass. */
    final double gain;
    int evaluations;

    BurnFit(double mu, Propulsion engine, FlightState before, AstroState after, Vector3 deltaV) {
        this.mu = mu;
        this.engine = engine;
        this.before = before;
        this.wanted = Coast.of(after, mu);
        this.node = after.t();
        this.dv = deltaV.norm();
        this.gain = engine.exhaustVelocity() * Math.expm1(dv / engine.exhaustVelocity());
        this.u = deltaV.scale(1 / dv);
        Vector3 k = Math.abs(u.x()) < 0.6 ? new Vector3(1, 0, 0) : new Vector3(0, 1, 0);
        Vector3 a = u.cross(k);
        this.e1 = a.scale(1 / a.norm());
        this.e2 = u.cross(e1);
    }

    static final double ROOM = 1.5;   // solve with a larger engine so that the throttle may pass 1

    Burn burn(double[] x, long duration, double room) {
        Vector3 d = u.plus(e1.scale(x[2])).plus(e2.scale(x[3]));
        d = d.scale(1 / d.norm());
        d = d.scale(1 / d.norm());
        Vector3 w = e1.scale(x[4]).plus(e2.scale(x[5]));
        long start = Math.round(x[0]);
        return new Burn(start, start + duration, x[1] / room, d, w);
    }

    /** Position and velocity at the end of the burn less those wanted; null if there is no state. */
    double[] residual(double[] x, long duration, double room) {
        evaluations++;
        long start = Math.round(x[0]);
        if (start < before.time() || !(x[1] > 0) || x[1] > room) return null;
        Propulsion p = room == 1 ? engine
                : new Propulsion(engine.dryMass(), engine.maxThrust() * room, engine.exhaustVelocity());
        Burn b = burn(x, duration, room);
        if (!(new FlightPath(mu, p, before, List.of(b)).at(b.end()) instanceof FlightResult.Success s)
                || !(wanted.at(b.end()) instanceof CoastResult.Success w)) return null;
        StateVector g = s.state().state(), h = w.state().state();
        Vector3 r = g.position().minus(h.position()), v = g.velocity().minus(h.velocity());
        left = s.state().propellant();
        return new double[] {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()};
    }

    double left;

    /** The full fit, or if that finds nothing good enough, one that corrects only the velocity. */
    Fit fit() {
        Fit full = turning();
        return good(full) ? full : failsOver(full, brief());
    }

    Fit failsOver(Fit full, Fit brief) {
        return good(brief) || full.failure() != null && brief.failure() == null ? brief : full;
    }

    boolean good(Fit f) {
        return f.failure() == null && f.position() <= 0.1 && f.velocity() <= 2e-5;
    }

    Fit turning() {
        double m0 = engine.dryMass() + before.propellant();
        double ve = engine.exhaustVelocity();
        double k = engine.maxThrust() / ve;
        double m1 = m0 * Math.exp(-dv / ve);
        if (m1 <= engine.dryMass()) return failed("propellant");
        double full = (m0 - m1) / k;
        double moved = ve * (full - m1 / k * Math.log(m0 / m1));
        double[] x = {node - (full - moved / dv) * 1e6, 1, 0, 0, 0, 0};
        // Slightly longer than needed, so that the throttle has room to correct for whole microseconds.
        long duration = (long) Math.ceil(full * 1e6 * 1.0002) + 1;
        x[1] = full * 1e6 / duration;
        for (int outer = 0; outer < 8; outer++) {
            if (!newton(x, duration)) return failed("no convergence");
            if (x[1] <= 1 && x[1] >= 0.998 || duration < 1000 && x[1] <= 1) break;
            long d2 = (long) Math.ceil(duration * x[1] * 1.0002) + 1;
            x[0] += (duration - d2) / 2.0;
            x[1] *= duration / (double) d2;
            duration = d2;
        }
        x[0] = Math.round(x[0]);
        if (SETTLE) settle(x, duration);
        double[] f = residual(x, duration, 1);
        if (f == null) return failed("final");
        return new Fit(burn(x, duration, 1), norm(f, 0), norm(f, 3), before.propellant() - left,
                evaluations, null);
    }

    static final boolean SETTLE = !Boolean.getBoolean("nosettle");

    /**
     * The start is a whole microsecond, which leaves up to |dv| times half of one in position. Leave
     * it, and choose the velocity that gives the orbit the wanted period, so that it does not grow.
     */
    void settle(double[] x, long duration) {
        double[] f = offPeriod(x, duration);
        if (f == null) return;
        double[][] slope = new double[3][3];
        for (int j = 0; j < 3; j++) {
            double[] y = x.clone();
            y[j + 1] -= 1e-4;       // downwards: the throttle may be at its limit
            double[] g = offPeriod(y, duration);
            if (g == null) return;
            for (int q = 0; q < 3; q++) slope[q][j] = (f[q] - g[q]) / 1e-4;
        }
        for (int i = 0; i < 10; i++) {
            double[][] a = new double[3][4];
            for (int q = 0; q < 3; q++) {
                System.arraycopy(slope[q], 0, a[q], 0, 3);
                a[q][3] = -f[q];
            }
            double[] d = solve(a);
            if (d == null) return;
            double[] y = x.clone();
            for (int j = 0; j < 3; j++) y[j + 1] += d[j];
            y[1] = Math.min(1, y[1]);
            double[] g = offPeriod(y, duration);
            // Until rounding stops it.
            if (g == null || norm(g, 0) >= norm(f, 0)) return;
            System.arraycopy(y, 0, x, 0, 6);
            f = g;
        }
    }

    /** Velocity at the end less the one that gives the wanted period from the position reached. */
    double[] offPeriod(double[] x, long duration) {
        double[] f = residual(x, duration, 1);
        if (f == null) return null;
        StateVector w = ((CoastResult.Success) wanted.at(Math.round(x[0]) + duration)).state().state();
        double r = w.position().norm(), v2 = w.velocity().dot(w.velocity());
        double along = -mu / (r * r * r) * w.position().dot(new Vector3(f[0], f[1], f[2])) / v2;
        Vector3 off = new Vector3(f[3], f[4], f[5]).minus(w.velocity().scale(along));
        return new double[] {off.x(), off.y(), off.z()};
    }

    /** Without turning: throttle and direction only, for the velocity. Right for burns too short to move the craft. */
    Fit brief() {
        double m0 = engine.dryMass() + before.propellant(), ve = engine.exhaustVelocity();
        double k = engine.maxThrust() / ve, m1 = m0 * Math.exp(-dv / ve), full = (m0 - m1) / k;
        if (m1 <= engine.dryMass()) return failed("propellant");
        double[] x = {node - (full - ve * (full - m1 / k * Math.log(m0 / m1)) / dv) * 1e6, 1, 0, 0, 0, 0};
        long duration = (long) Math.ceil(full * 1e6 * 1.0002) + 1;
        x[1] = full * 1e6 / duration;
        x[0] = Math.round(x[0]);
        for (int i = 0; i < 4; i++) {
            double[] f = residual(x, duration, ROOM);
            if (f == null) return failed("brief");
            Vector3 off = new Vector3(f[3], f[4], f[5]);
            x[1] -= off.dot(u) / gain * x[1];
            x[2] -= off.dot(e1) / dv;
            x[3] -= off.dot(e2) / dv;
        }
        if (x[1] > 1) x[1] = 1;
        double[] f = residual(x, duration, 1);
        return f == null ? failed("brief end")
                : new Fit(burn(x, duration, 1), norm(f, 0), norm(f, 3), before.propellant() - left, evaluations, null);
    }

    boolean newton(double[] x, long duration) {
        double T = duration / 1e6;
        double[] step = {Math.max(1, Math.round(duration * 1e-3)), 1e-4, 1e-4, 1e-4, 1e-4 / T, 1e-4 / T};
        double best = Double.POSITIVE_INFINITY;
        double[] at = x.clone();
        for (int i = 0; i < 25; i++) {
            at[0] = Math.round(at[0]);
            double[] f = residual(at, duration, ROOM);
            if (f == null) return false;
            double size = norm(f, 0) / T + norm(f, 3);
            if (size < best) {
                System.arraycopy(at, 0, x, 0, 6);
            }
            if (i > 2 && size > best * 0.5) return size < 1e-3 * dv + 1e-4;
            best = Math.min(best, size);
            double[][] a = new double[6][7];
            for (int j = 0; j < 6; j++) {
                double[] y = at.clone();
                y[j] += step[j];
                double[] g = residual(y, duration, ROOM);
                if (g == null) return false;
                for (int q = 0; q < 6; q++) a[q][j] = (g[q] - f[q]) / step[j] * scale(j, T);
            }
            for (int q = 0; q < 6; q++) {
                a[q][6] = -f[q];
                if (q < 3) for (int j = 0; j < 7; j++) a[q][j] /= T;
            }
            double[] d = solve(a);
            if (d == null) return false;
            double limit = 1;
            for (int j = 1; j < 6; j++) limit = Math.max(limit, Math.abs(d[j]) / 0.5);
            limit = Math.max(limit, Math.abs(d[0]) / 0.3);
            for (int j = 0; j < 6; j++) at[j] += d[j] * scale(j, T) / limit;
        }
        return true;
    }

    static double scale(int j, double T) {
        return j == 0 ? T * 1e6 : j >= 4 ? 1 / T : 1;
    }

    static double[] solve(double[][] a) {
        int n = a.length;
        for (int c = 0; c < n; c++) {
            int p = c;
            for (int r = c; r < n; r++) if (Math.abs(a[r][c]) > Math.abs(a[p][c])) p = r;
            if (!(Math.abs(a[p][c]) > 0)) return null;
            double[] t = a[c]; a[c] = a[p]; a[p] = t;
            for (int r = 0; r < n; r++) if (r != c) {
                double m = a[r][c] / a[c][c];
                for (int q = c; q <= n; q++) a[r][q] -= m * a[c][q];
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) x[i] = a[i][n] / a[i][i];
        return x;
    }

    static double norm(double[] f, int o) {
        return Math.sqrt(f[o] * f[o] + f[o + 1] * f[o + 1] + f[o + 2] * f[o + 2]);
    }

    Fit failed(String why) {
        return new Fit(null, 0, 0, 0, evaluations, why);
    }
}
