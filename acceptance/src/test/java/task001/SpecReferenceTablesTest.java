package task001;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * The analytical reference cases exactly as published in the task specification
 * (docs/tasks/001-orbital-simulator.md, "Analytical reference cases"), checked against the
 * specification's own numbers and the contract's accuracy targets without the 8 kappa
 * conditioning allowance (the contract states it is negligible for these cases). Covers: the tables, full period and 100 periods, negative durations
 * by mirror symmetry, the t / -t round trip, and the same cases rotated into 3-D.
 */
class SpecReferenceTablesTest {

    static final double MU = 3.986004418e14;
    static final double P_CIRC = 5828.516637686015;
    static final double P_ELL = 16485.534555065587;

    record Case(String name, double[] r0, double[] v0, double t, double[] r, double[] v, boolean hundred) {}

    static double[] a(double x, double y, double z) {
        return new double[] {x, y, z};
    }

    static List<Case> planar() {
        double[] r0 = a(7_000_000, 0, 0);
        double[] vc = a(0, 7546.053290107542, 0);
        double[] ve = a(0, 9241.990066306838, 0);
        double[] vh = a(0, 11931.35787087359, 0);
        double[] vp = a(0, 10671.730905260201, 0);
        List<Case> c = new ArrayList<>();
        c.add(new Case("circular quarter period", r0, vc, P_CIRC / 4, a(0, 7_000_000, 0), a(-7546.053290107542, 0, 0), false));
        c.add(new Case("circular one period", r0, vc, P_CIRC, r0, vc, false));
        c.add(new Case("circular 100 periods", r0, vc, 100 * P_CIRC, r0, vc, true));
        c.add(new Case("elliptical t1", r0, ve, 2809.5064817909283, a(-7_000_000, 12124355.65298214, 0),
                a(-5335.865452630101, 0, 0), false));
        c.add(new Case("elliptical half period", r0, ve, 8242.767277532794, a(-21_000_000, 0, 0),
                a(0, -3080.6633554356126, 0), false));
        c.add(new Case("elliptical one period", r0, ve, P_ELL, r0, ve, false));
        c.add(new Case("elliptical 100 periods", r0, ve, 100 * P_ELL, r0, ve, true));
        c.add(new Case("hyperbolic", r0, vh, 2001.4044884238851, a(-603128.887413412, 18394808.293585036, 0),
                a(-4769.979847385357, 7002.4166458265445, 0), false));
        c.add(new Case("parabolic", r0, vp, 1749.1695426339586, a(0, 14_000_000, 0),
                a(-5335.865452630101, 5335.865452630101, 0), false));
        return c;
    }

    /** Spec: state at -t mirrors the state at t: (x,y,0)->(x,-y,0), (vx,vy,0)->(-vx,vy,0). */
    static Case mirrored(Case c) {
        return new Case(c.name + " (negative duration)", c.r0, c.v0, -c.t, a(c.r[0], -c.r[1], 0), a(-c.v[0], c.v[1], 0), c.hundred);
    }

    /** A fixed proper rotation R = Rz(0.7) Rx(0.9) Rz(0.3) taking the plane out of xy. */
    static final double[][] R = rotation(0.7, 0.9, 0.3);

    static double[][] rotation(double om, double inc, double w) {
        double cO = Math.cos(om), sO = Math.sin(om), ci = Math.cos(inc), si = Math.sin(inc), cw = Math.cos(w), sw = Math.sin(w);
        return new double[][] {
            {cO * cw - sO * sw * ci, -cO * sw - sO * cw * ci, sO * si},
            {sO * cw + cO * sw * ci, -sO * sw + cO * cw * ci, -cO * si},
            {sw * si, cw * si, ci}
        };
    }

    static double[] rot(double[] x) {
        double[] y = new double[3];
        for (int i = 0; i < 3; i++) {
            y[i] = R[i][0] * x[0] + R[i][1] * x[1] + R[i][2] * x[2];
        }
        return y;
    }

    static Case rotated(Case c) {
        return new Case(c.name + " (3-D)", rot(c.r0), rot(c.v0), c.t, rot(c.r), rot(c.v), c.hundred);
    }

    static StateVector state(double[] r, double[] v) {
        return new StateVector(new Vector3(r[0], r[1], r[2]), new Vector3(v[0], v[1], v[2]));
    }

    static List<Case> all() {
        List<Case> out = new ArrayList<>();
        for (Case c : planar()) {
            out.add(c);
            out.add(mirrored(c));
        }
        List<Case> rotatedCases = out.stream().map(SpecReferenceTablesTest::rotated).toList();
        out.addAll(rotatedCases);
        return out;
    }

    /** Contract targets for a published case, kappa = 0: N = 100 for the 100-period cases, else 1. */
    static Accuracy.Limits limits(Case c) {
        return Accuracy.limits(c.r0, c.v0, c.r, c.v, MU, c.hundred ? 100 : 1, 0, 0);
    }

    static void check(Case c, double[] rGot, double[] vGot, double[] rExp, double[] vExp, Accuracy.Limits lim, String what) {
        double ep = Accuracy.dist(rGot, rExp);
        double ev = Accuracy.dist(vGot, vExp);
        Accuracy.Drift d = Accuracy.drift(c.r0, c.v0, rGot, vGot, MU);
        List<String> v = Accuracy.violations(new Accuracy.Measured(ep, ev, d), lim);
        assertTrue(v.isEmpty(), c.name + " " + what + ": " + String.join("; ", v));
    }

    @TestFactory
    Stream<DynamicTest> publishedTables() {
        return all().stream().map(c -> DynamicTest.dynamicTest(c.name + " t=" + c.t, () -> {
            var s = Checks.success(Engines.standard().propagate(state(c.r0, c.v0), MU, c.t), c.name);
            Checks.elapsed(s, c.t, c.name);
            check(c, Accuracy.arr(s.state().position()), Accuracy.arr(s.state().velocity()), c.r, c.v,
                    limits(c), "vs published table");
        }));
    }

    /** Spec: propagating by t and then by -t returns the initial state (supplementary). */
    @TestFactory
    Stream<DynamicTest> roundTrip() {
        return all().stream().map(c -> DynamicTest.dynamicTest(c.name + " t then -t", () -> {
            var e = Engines.standard();
            var s1 = Checks.success(e.propagate(state(c.r0, c.v0), MU, c.t), c.name);
            var s2 = Checks.success(e.propagate(s1.state(), MU, -c.t), c.name + " back");
            // two propagations, each allowed the limit
            Accuracy.Limits lim = limits(c).times(2);
            check(c, Accuracy.arr(s2.state().position()), Accuracy.arr(s2.state().velocity()), c.r0, c.v0, lim,
                    "round trip");
        }));
    }
}
