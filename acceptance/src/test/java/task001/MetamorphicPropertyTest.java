package task001;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Metamorphic properties of the exact two-body flow, checked on seeded random,
 * well-conditioned orbits inside the supported range (also after scaling) (e in [0, 3] excluding |e-1| < 0.02, periapsis >= 1e-3 |r0|,
 * up to 3 periods or 10 dynamical times). No reference values are needed: each property
 * relates two engine results, so each comparison is allowed twice the agreed limit plus
 * a conditioning allowance of 1e-12 of the orbit's length and speed scales.
 *
 * <ul>
 *   <li>Length scaling: (lambda r, v, lambda mu, lambda t) -> (lambda r_f, v_f), lambda = 2^k.
 *   <li>Time scaling: (r, v/k, mu/k^2, k t) -> (r_f, v_f/k), k = 2^m.
 *   <li>Time reversal: from (r_f, -v_f), propagating by t returns to (r0, -v0).
 *   <li>Composition: propagating by t1 then t2 equals propagating by t1 + t2 (exact sum).
 *   <li>Exact isometries: an axis permutation and a reflection commute with propagation.
 * </ul>
 */
class MetamorphicPropertyTest {

    static final int CASES = 400;
    static final List<String> REPORT = new ArrayList<>();

    static double[] a(Vector3 v) {
        return Accuracy.arr(v);
    }

    static StateVector scale(StateVector s, double kr, double kv) {
        return new StateVector(Vec.scale(s.position(), kr), Vec.scale(s.velocity(), kv));
    }

    static PropagationResult.Success run(StateVector s, double mu, double dt, String ctx) {
        return Checks.success(Engines.standard().propagate(s, mu, dt), ctx);
    }

    /** Compare two states that should coincide; returns the worst error / tolerance. */
    static double compare(StateVector got, StateVector exp, Orbits.Sample o, double lengthUnit, double speedUnit, String ctx,
            List<String> problems) {
        double factor = o.periods() < 0 ? 1 : Math.max(1, o.periods());
        double tolR = 2 * (0.01 * factor / lengthUnit) + 1e-12 * o.scaleR();
        double tolV = 2 * (1e-5 * factor / speedUnit) + 1e-12 * o.scaleV();
        double er = Accuracy.dist(a(got.position()), a(exp.position()));
        double ev = Accuracy.dist(a(got.velocity()), a(exp.velocity()));
        if (!(er <= tolR) || !(ev <= tolV)) {
            problems.add(String.format("%s: |dr|=%.3e (tol %.3e), |dv|=%.3e (tol %.3e)", ctx, er, tolR, ev, tolV));
        }
        return Math.max(er / tolR, ev / tolV);
    }

    interface Property {
        double check(Orbits.Sample o, SplittableRandom rnd, List<String> problems);
    }

    static void forAll(String name, long seed, Property p) {
        SplittableRandom rnd = new SplittableRandom(seed);
        List<String> problems = new ArrayList<>();
        double worst = 0;
        for (int i = 0; i < CASES && problems.size() < 10; i++) {
            Orbits.Sample o = Orbits.random(rnd);
            worst = Math.max(worst, p.check(o, rnd, problems));
        }
        synchronized (REPORT) {
            REPORT.add(String.format("%-22s worst error/tolerance %.3e over %d cases", name, worst, CASES));
        }
        assertTrue(problems.isEmpty(), name + ":\n" + String.join("\n", problems));
    }

    @Test
    void lengthScaling() {
        forAll("length scaling", 1, (o, rnd, pr) -> {
            double lambda;
            do { // keep the scaled input inside the supported range, where success is required
                lambda = Math.scalb(1.0, rnd.nextInt(-20, 21));
            } while (!Checks.inRange(Vec.norm(o.state().position()) * lambda, lambda * o.mu(), lambda * o.dt()));
            var base = run(o.state(), o.mu(), o.dt(), "base");
            var scaled = run(scale(o.state(), lambda, 1), lambda * o.mu(), lambda * o.dt(), "scaled");
            StateVector back = scale(scaled.state(), 1 / lambda, 1);
            return compare(back, base.state(), o, Math.min(1, lambda), 1, "lambda=" + lambda + " " + o, pr);
        });
    }

    @Test
    void timeScaling() {
        forAll("time scaling", 2, (o, rnd, pr) -> {
            double k;
            do { // keep the scaled input inside the supported range, where success is required
                k = Math.scalb(1.0, rnd.nextInt(-12, 13));
            } while (!Checks.inRange(Vec.norm(o.state().position()), o.mu() / (k * k), k * o.dt()));
            var base = run(o.state(), o.mu(), o.dt(), "base");
            var scaled = run(scale(o.state(), 1, 1 / k), o.mu() / (k * k), k * o.dt(), "scaled");
            StateVector back = scale(scaled.state(), 1, k);
            return compare(back, base.state(), o, 1, Math.min(1, 1 / k), "k=" + k + " " + o, pr);
        });
    }

    @Test
    void timeReversal() {
        forAll("time reversal", 3, (o, rnd, pr) -> {
            var fwd = run(o.state(), o.mu(), o.dt(), "forward");
            StateVector flipped = new StateVector(fwd.state().position(), Vec.scale(fwd.state().velocity(), -1));
            var back = run(flipped, o.mu(), o.dt(), "reversed");
            StateVector expect = new StateVector(o.state().position(), Vec.scale(o.state().velocity(), -1));
            return compare(back.state(), expect, o, 1, 1, "reversal " + o, pr);
        });
    }

    @Test
    void composition() {
        forAll("composition", 4, (o, rnd, pr) -> {
            double t1 = Math.rint(o.dt() * rnd.nextDouble(-0.5, 1.5) * 64) / 64;
            double t2 = o.dt() - t1; // exact: both are multiples of 1/64 below 2^42
            var whole = run(o.state(), o.mu(), o.dt(), "whole");
            var first = run(o.state(), o.mu(), t1, "first");
            var second = run(first.state(), o.mu(), t2, "second");
            return compare(second.state(), whole.state(), o, 1, 1, "t1=" + t1 + " t2=" + t2 + " " + o, pr);
        });
    }

    static StateVector map(StateVector s, UnaryOperator<Vector3> f) {
        return new StateVector(f.apply(s.position()), f.apply(s.velocity()));
    }

    @Test
    void exactIsometries() {
        UnaryOperator<Vector3> perm = v -> new Vector3(v.z(), v.x(), v.y());
        UnaryOperator<Vector3> refl = v -> new Vector3(v.x(), -v.y(), v.z());
        forAll("permutation/reflection", 5, (o, rnd, pr) -> {
            var base = run(o.state(), o.mu(), o.dt(), "base");
            double w = 0;
            for (UnaryOperator<Vector3> f : List.of(perm, refl)) {
                var img = run(map(o.state(), f), o.mu(), o.dt(), "image");
                w = Math.max(w, compare(img.state(), map(base.state(), f), o, 1, 1, "isometry " + o, pr));
            }
            return w;
        });
    }

    @AfterAll
    static void report() {
        Reports.write("metamorphic.txt", REPORT);
    }
}
