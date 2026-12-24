import java.util.*;
import spacemod.bodies.*;
import spacemod.events.*;
import spacemod.frames.*;
import spacemod.motion.*;
import spacemod.orbit.*;
import spacemod.time.UniverseClock;
import spacemod.trajectory.*;

/** Patched-conic Earth-Moon flights on the real core, and what the Moon's gravity parameter changes. */
public final class Transfer {
    static final BodyCatalog C = new BodyCatalog();
    static final String E = BodyCatalog.EARTH, M = BodyCatalog.MOON;
    static final double MUE = C.body(E).mu(), MUM = C.body(M).mu(), RM = C.body(M).radius();
    static final long DAY = 86_400_000_000L;

    static Vector3 unit(Vector3 v) { return v.scale(1 / v.norm()); }
    /** periapsis, eccentricity */
    static double[] shape(double mu, StateVector s) {
        Vector3 r = s.position(), v = s.velocity(), h = r.cross(v);
        double e = v.cross(h).scale(1 / mu).minus(unit(r)).norm();
        return new double[] {h.dot(h) / mu / (1 + e), e};
    }
    static AstroState depart(long t0, double phi, double apo) {
        StateVector m = C.state(M, t0);
        Vector3 n = unit(m.position().cross(m.velocity())), x = unit(m.position()), y = n.cross(x);
        double r = C.body(E).radius() + 400e3, v = Math.sqrt(2 * MUE * apo / (r * (r + apo)));
        Vector3 rh = x.scale(Math.cos(phi)).plus(y.scale(Math.sin(phi)));
        return new AstroState(E, t0, new StateVector(rh.scale(r), n.cross(rh).scale(v)));
    }
    static double perilune(PatchedCoast p) {
        for (var a : p.arcs) if (a.coast().anchor().body().equals(M))
            return shape(MUM, a.coast().anchor().state())[0] - RM;
        return Double.NaN;
    }
    static double distance(PatchedCoast p, long t) {
        AstroState a = ((TrajectoryResult.Success) p.at(t)).state();
        return (a.body().equals(M) ? a : BodyFrames.convert(BodyTree.of(C), a, M)).state().position().norm();
    }
    public static void main(String[] x) {
        double soi = PatchedCoast.soi(C, M);
        System.out.printf("Moon SOI %.0f km, Earth SOI %.0f km%n", soi / 1e3, PatchedCoast.soi(C, E) / 1e3);
        long t0 = 10 * DAY, H = t0 + 20 * DAY;
        double apo = 1.03 * 384.4e6, best = Double.NaN;
        // The transfers that reach the Moon, and one refined to a 100 km perilune.
        Double prev = null; double prevPhi = 0;
        for (double d = 0; d < 360; d += .25) {
            double phi = Math.toRadians(d);
            double p = perilune(new PatchedCoast(C, depart(t0, phi, apo), t0 + 6 * DAY, 1.01));
            if (!Double.isNaN(p) && prev != null && (prev - 100e3) * (p - 100e3) < 0 && Double.isNaN(best)) {
                double lo = prevPhi, hi = phi; boolean down = prev > 100e3;
                for (int i = 0; i < 60; i++) {
                    double mid = (lo + hi) / 2;
                    boolean above = perilune(new PatchedCoast(C, depart(t0, mid, apo), t0 + 6 * DAY, 1.01)) > 100e3;
                    if (above == down) lo = mid; else hi = mid;
                }
                best = hi;
            }
            prev = Double.isNaN(p) ? null : p; prevPhi = phi;
        }
        AstroState a = depart(t0, best, apo);
        long c0 = System.nanoTime();
        PatchedCoast p = new PatchedCoast(C, a, H, 1.01);
        System.out.printf("transfer built in %.1f ms, %d evaluations%n", (System.nanoTime() - c0) / 1e6, p.evaluations);
        BodyTree tree = BodyTree.of(C);
        for (int i = 0; i < p.arcs.size(); i++) {
            var arc = p.arcs.get(i); AstroState s = arc.coast().anchor();
            double[] sh = shape(C.body(s.body()).mu(), s.state());
            System.out.printf("  arc %d about %-14s from day %7.3f  e=%.4f  periapsis altitude %.1f km%n", i,
                    s.body(), (arc.start() - t0) / (double) DAY, sh[1], (sh[0] - C.body(s.body()).radius()) / 1e3);
            if (i > 0) {
                AstroState before = ((TrajectoryResult.Success) p.arcs.get(i - 1).coast().at(arc.start())).state();
                AstroState back = BodyFrames.convert(tree, s, before.body());
                System.out.printf("    hand-off step: %.3g m, %.3g m/s%n",
                        back.state().position().minus(before.state().position()).norm(),
                        back.state().velocity().minus(before.state().velocity()).norm());
            }
        }
        // The product's search over the joined path, against sampling every second.
        EventSearch search = new EventSearch(C);
        Subject s = Subject.object(new UUID(0, 1), p), moon = Subject.body(C, M);
        double D = RM + 5e6;
        var cr = search.crossings(s, moon, D, t0, H);
        int n = 0; boolean in = false;
        for (long t = t0; t <= H; t += 1_000_000) {
            boolean now = distance(p, t) <= D;
            if (now != in) n++;
            in = now;
        }
        System.out.printf("5000 km range over 20 days: search %d changes (%s, %d evaluations), 1 s sampling %d%n",
                cr.instants().size(), cr.end(), cr.evaluations(), n);
        try { search.apsides(s, t0, H); System.out.println("apsides: accepted"); }
        catch (RuntimeException e) { System.out.println("apsides: " + e.getMessage()); }
        // In the schedule.
        var clock = UniverseClock.ofMicros(t0);
        var sch = new EventSchedule(C, clock, EventSchedule.Settings.defaults());
        sch.add(new UUID(0, 1), new EventSchedule.Registration(p, 10.0));
        while (clock.micros() < H - DAY) {
            var d = sch.advance(H - DAY);
            for (Event e : d.events()) System.out.printf("  event %-16s day %.4f%n", e.kind(), (e.instant() - t0) / (double) DAY);
        }
        // Leaving at the entering radius: repeated hand-offs?
        int worst = 0, worstOk = 0;
        for (int i = 0; i < 400; i++) {
            AstroState q = depart(t0, best + Math.toRadians(-20 + i * .1), apo);
            try { worst = Math.max(worst, new PatchedCoast(C, q, t0 + 12 * DAY, 1.0).arcs.size()); }
            catch (RuntimeException e) { worst = 999; }
            worstOk = Math.max(worstOk, new PatchedCoast(C, q, t0 + 12 * DAY, 1.01).arcs.size());
        }
        System.out.printf("most arcs in 400 transfers: leave = enter %d, leave = 1.01 enter %d%n", worst, worstOk);
        // Orbit that can never reach the Moon: cost of proving it for 1000 days.
        AstroState leo = depart(t0, 0, C.body(E).radius() + 400e3);
        c0 = System.nanoTime();
        PatchedCoast l = new PatchedCoast(C, leo, t0 + 1000 * DAY, 1.01);
        System.out.printf("LEO, 1000 days: %d arcs, %d evaluations, %.1f ms%n", l.arcs.size(), l.evaluations, (System.nanoTime() - c0) / 1e6);
        // A resonant-ish high ellipse that keeps meeting the Moon's shell.
        c0 = System.nanoTime();
        PatchedCoast hi = new PatchedCoast(C, depart(t0, 1.0, 330e6), t0 + 200 * DAY, 1.01);
        System.out.printf("330,000 km apogee, 200 days: %d arcs, %d evaluations, %.1f ms%n", hi.arcs.size(), hi.evaluations, (System.nanoTime() - c0) / 1e6);

        // ---- the Moon's gravity parameter ----
        double am = 384.4e6;
        for (double mu : new double[] {MUE, MUE + MUM})
            System.out.printf("Moon's period with mu=%.6g: %.4f days%n", mu, 2 * Math.PI * Math.sqrt(am * am * am / mu) / 86400);
        StateVector m0 = C.state(M, 0);
        double k = Math.sqrt((MUE + MUM) / MUE);
        StateVector m0b = new StateVector(m0.position(), m0.velocity().scale(k));
        for (int d : new int[] {1, 5, 14, 27, 365}) {
            Vector3 p1 = C.state(M, d * DAY).position();
            Vector3 p2 = ((PropagationResult.Success) ExactPropagation.propagate(m0b, MUE + MUM, d * DAY)).state().position();
            System.out.printf("  Moon displaced after %d days: %.0f km%n", d, p1.minus(p2).norm() / 1e3);
        }
        // Equilateral point in the restricted three-body problem, circular Moon, Earth-centred frame with the
        // indirect term: acceleration left over when the Moon turns at each rate.
        for (double mu : new double[] {MUE, MUE + MUM}) {
            double w2 = mu / (am * am * am);
            double rx = am / 2, ry = am * Math.sqrt(3) / 2;
            double ax = -MUE * rx / Math.pow(am, 3) - MUM * (rx - am) / Math.pow(am, 3) - MUM / (am * am) + w2 * rx;
            double ay = -MUE * ry / Math.pow(am, 3) - MUM * ry / Math.pow(am, 3) + w2 * ry;
            System.out.printf("  L4 residual acceleration with mu=%.6g: %.3g m/s^2%n", mu, Math.hypot(ax, ay));
        }
        // Declination limits: angle between the Moon's orbital plane and Earth's equator in the model.
        Vector3 nm = unit(m0.position().cross(m0.velocity()));
        System.out.printf("Moon's orbit is inclined %.2f deg to the model's equator%n",
                Math.toDegrees(Math.acos(nm.dot(C.axes(E, 0).pole()))));
    }
}
