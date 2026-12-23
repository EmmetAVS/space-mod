import java.util.List;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.*;
import spacemod.frames.AstroState;
import spacemod.orbit.*;

/** PLAT-06 planning probes: each prints what it measured. See the ExecPlan for how to run it. */
public final class Probe {
    static final BodyCatalog CATALOG = new BodyCatalog();
    static final double MU = CATALOG.body(BodyCatalog.EARTH).mu();

    public static void main(String[] args) {
        oldAnchor();
        burnSteps();
        apoapsis();
        nearRadial();
    }

    /** A saved anchor with an extreme but valid time, asked for at clock 0 and at a day. */
    static void oldAnchor() {
        StateVector s = Placement.circular(CATALOG.body(BodyCatalog.EARTH), 400_000, 51.6);
        for (long t : new long[] {Long.MIN_VALUE, -9_000_000_000_000_000_000L, -31_557_600_000_000L * 100}) {
            CoastingOrbit orbit = new CoastingOrbit(new AstroState(BodyCatalog.EARTH, t, s), CATALOG);
            long start = System.nanoTime();
            String out;
            try {
                out = orbit.stateAt(50_000).getClass().getSimpleName();
            } catch (RuntimeException e) {
                out = "throws " + e;
            }
            System.out.printf("oldAnchor t=%d: %s in %.1f ms%n", t, out, (System.nanoTime() - start) / 1e6);
        }
    }

    /** The mod commits one burn a tick; compare 600 of those with one 30 s burn. */
    static void burnSteps() {
        Propulsion engine = new Propulsion(1000, 20_000, 3000);
        StateVector s = Placement.circular(CATALOG.body(BodyCatalog.EARTH), 400_000, 51.6);
        Vector3 dir = new Vector3(0, 1, 0);
        for (double rate : new double[] {0, Math.toRadians(45)}) {
            Vector3 spin = new Vector3(0, 0, rate);
            long end = 29_950_000;
            FlightState one = state(new FlightPath(MU, engine, new FlightState(0, s, 200),
                    List.of(new Burn(0, end, 1, dir, spin))).at(end));
            FlightState f = new FlightState(0, s, 200);
            for (long t = 0; t < end; t += 50_000) {
                double a = rate * t / 1e6;
                Vector3 d = new Vector3(-Math.sin(a), Math.cos(a), 0);
                f = state(new FlightPath(MU, engine, f, List.of(new Burn(t, t + 50_000, 1, d, spin))).at(t + 50_000));
            }
            System.out.printf("burnSteps spin=%.3f rad/s: dr=%.3e m dv=%.3e m/s dfuel=%.3e kg%n", rate,
                    one.state().position().minus(f.state().position()).norm(),
                    one.state().velocity().minus(f.state().velocity()).norm(),
                    one.propellant() - f.propellant());
        }
    }

    static FlightState state(FlightResult r) {
        return ((FlightResult.Success) r).state();
    }

    /** UI-02 asks for apoapsis within 1 m and period within 0.01 s: spread of neighbouring inputs. */
    static void apoapsis() {
        double rp = 6.8e6;
        for (double ra : new double[] {4e8, 1e10, 1e12}) {
            double v = Math.sqrt(2 * MU * ra / (rp * (rp + ra)));
            double lo = Double.POSITIVE_INFINITY, hi = 0, tl = Double.POSITIVE_INFINITY, th = 0;
            for (int i = -3; i <= 3; i++) {
                Placement.Shape shape = Placement.shape(MU, new StateVector(new Vector3(rp, 0, 0),
                        new Vector3(0, v + i * Math.ulp(v), 0)));
                lo = Math.min(lo, shape.apoapsis()); hi = Math.max(hi, shape.apoapsis());
                tl = Math.min(tl, shape.periodSeconds()); th = Math.max(th, shape.periodSeconds());
            }
            System.out.printf("apoapsis ra=%.0e m: spread over 7 neighbouring speeds %.3g m, period %.3g s%n",
                    ra, hi - lo, th - tl);
        }
    }

    /** Cost of one call for falls that end near the 1e-6 distance rule. */
    static void nearRadial() {
        KeplerPropagator k = new KeplerPropagator();
        double r0 = 6.8e6;
        double worst = 0, sum = 0;
        int n = 0;
        for (int i = 0; i < 4000; i++) {
            double fraction = 1e-6 * (1 + (i - 2000) * 1e-13);
            double vt = Math.sqrt(2 * MU * fraction / (r0 * (1 + fraction)));
            StateVector s = new StateVector(new Vector3(r0, 0, 0), new Vector3(0, vt, 0));
            long start = System.nanoTime();
            k.propagate(s, MU, 3000);
            double ms = (System.nanoTime() - start) / 1e6;
            if (i >= 500) { worst = Math.max(worst, ms); sum += ms; n++; }
        }
        System.out.printf("nearRadial within 2e-10 of the rule: mean %.4f ms, worst %.3f ms%n", sum / n, worst);
    }
}
