package core11;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;

/**
 * R4: KeplerPropagator against the propagator of main at approval, built from git. Its first, third
 * and fourth bullets are asserted as CORE-13 R3 replaces them.
 */
class PropagatorTest {
    private int compared;
    private int mustMatch;
    private int changed;
    private int accuracyChecked;
    private double worstRatio;
    private final C.Failures bits = new C.Failures();
    private final C.Failures unchanged = new C.Failures();
    private final C.Failures nowFails = new C.Failures();
    private final C.Failures accuracy = new C.Failures();
    private int unknownEnd;

    private void compare(double[] r, double[] v, double mu, double dt, SolverSettings settings) {
        var now = settings == null ? new KeplerPropagator() : new KeplerPropagator(settings);
        var before = settings == null ? new core11.earlier.KeplerPropagator()
            : new core11.earlier.KeplerPropagator(new core11.earlier.SolverSettings(settings.maxIterations(),
                settings.relativeTolerance(), settings.minimumDistanceFraction()));
        PropagationResult got = now.propagate(C.state(r, v), mu, dt);
        var old = before.propagate(new core11.earlier.StateVector(new core11.earlier.Vector3(r[0], r[1], r[2]),
            new core11.earlier.Vector3(v[0], v[1], v[2])), mu, dt);
        compared++;
        boolean same = got.toString().equals(old.toString());
        String where = "mu=" + mu + " r=" + java.util.Arrays.toString(r) + " v=" + java.util.Arrays.toString(v)
            + " dt=" + dt + (settings == null ? "" : " " + settings) + " earlier=" + old + " now=" + got;
        double fraction = settings == null ? 1e-6 : settings.minimumDistanceFraction();
        boolean supported = false;
        boolean finite = Double.isFinite(mu) && mu > 0 && Double.isFinite(dt) && C.norm(r) > 0
            && C.norm(C.cross(r, v)) > 0 && Double.isFinite(C.norm(r)) && Double.isFinite(C.norm(v));
        C.Elements el = null;
        if (finite && mu >= 1e-2 && mu <= 2e20 && C.norm(r) >= 10 && C.norm(r) <= 1.5e13
                && Math.abs(dt) <= 2_592_000) {
            el = C.elements(r, v, mu);
            supported = el.eccentricity() <= 10;
        }
        String reason = old instanceof core11.earlier.PropagationResult.Failure f ? f.reason().name() : null;
        // CORE-13 R3: default settings, up to 30 days, an ellipse about a catalog body.
        boolean kept = false;
        if (old instanceof core11.earlier.PropagationResult.Success s) {
            var p = s.state().position();
            kept = settings == null && Math.abs(dt) <= 2_592_000 && finite
                && C.keptByCore13(r, v, C.a(p.x(), p.y(), p.z()), mu);
        } else if (reason.equals("INVALID_INPUT") || reason.startsWith("UNSUPPORTED")) {
            if (!same) {
                unchanged.add(where);
            }
            return;
        } else {
            double[] end = finite ? C.move(new double[] {r[0], r[1], r[2], v[0], v[1], v[2]}, mu, dt) : null;
            if (finite && !(Double.isFinite(end[0]) && Double.isFinite(end[1]) && Double.isFinite(end[2]))) {
                // Magnitudes far outside CORE-01's range: the exact end distance is not computed here.
                unknownEnd++;
                return;
            }
            if (supported && got instanceof PropagationResult.Success) {
                // An earlier failure inside the range would have been a CORE-01 defect; allowed to mend.
                return;
            }
            // CORE-13 R3: a failure stays a failure with the same reason.
            if (settings == null && (mu == C.EARTH || mu == C.MOON || mu == C.SUN) && Math.abs(dt) <= 2_592_000
                    && !(got instanceof PropagationResult.Failure g && g.reason().name().equals(reason))) {
                unchanged.add(where);
            }
        }
        if (kept) {
            mustMatch++;
            if (!same) {
                bits.add(where);
            }
            return;
        }
        if (!same) {
            changed++;
        }
        if (old instanceof core11.earlier.PropagationResult.Success && supported && fraction >= 1e-6) {
            if (!(got instanceof PropagationResult.Success)) {
                // The third bullet's exception: a span that meets the near-radial rule (CORE-13 R1).
                if (!(((PropagationResult.Failure) got).reason() == spacemod.orbit.FailureReason.UNSUPPORTED_MIN_DISTANCE
                        && meetsRule(r, v, mu, dt, fraction, el))) {
                    nowFails.add(where);
                }
                return;
            }
        }
        // Every result that may differ is checked, changed or not, so the sample does not depend on
        // the candidate.
        if (got instanceof PropagationResult.Success s && supported && s.diagnostics().accuracyGuaranteed()) {
            accuracyChecked++;
            double ratio = Limits.worst(r, v, mu, DD.of(dt), s.state(), true);
            worstRatio = Math.max(worstRatio, ratio);
            if (!(ratio <= 1)) {
                accuracy.add("error/limit=" + ratio + " " + where);
            }
        }
    }

    /** The near-radial rule by the reference: an end, or a periapsis the span passes, below f |r0|. */
    private static boolean meetsRule(double[] r, double[] v, double mu, double dt, double fraction, C.Elements el) {
        double limit = fraction * C.norm(r) * (1 + 1e-15);
        if (Ref.at(r, v, mu, dt).radius() < limit) {
            return true;
        }
        if (el.periapsis() >= limit) {
            return false;
        }
        double radial = C.dot(r, v) * Math.signum(dt);
        double[] end = C.move(new double[] {r[0], r[1], r[2], v[0], v[1], v[2]}, mu, dt);
        return Math.abs(dt) >= el.period()
            || radial < 0 && C.dot(C.pos(end), C.vel(end)) * Math.signum(dt) > 0
            || radial > 0 && Math.abs(dt) > el.period() / 2;
    }

    private void compare(double[] state, double mu, double dt) {
        compare(C.pos(state), C.vel(state), mu, dt, null);
    }

    private void finish(String name, int minMustMatch, int minChecked) {
        String summary = name + ": " + compared + " compared, " + mustMatch + " bound to be identical, " + changed
            + " of the others differ, " + accuracyChecked + " checked against the reference, worst error/limit "
            + worstRatio + ", " + unknownEnd + " with no computable end";
        C.report("r4-" + name + ".txt", summary + "\n");
        System.out.println(summary);
        bits.check("CORE-13 R3 bit-identity for ellipses about a catalog body");
        unchanged.check("R4 unchanged failures");
        nowFails.check("R4 no new failures inside the range but by the near-radial rule");
        accuracy.check("R4 accuracy of results that may differ");
        assertTrue(mustMatch >= minMustMatch && accuracyChecked >= minChecked, "suite defect: " + summary);
    }

    private static double[] randomState(Random g, double mu, double q, double e) {
        double[] peri = C.periapsisState(g, mu, q, e);
        double unit = Math.sqrt(q * q * q / mu);
        double span = e < 1 ? Math.min(2 * Math.PI * unit / Math.pow(1 - e, 1.5), 3e6) : Math.min(30 * unit, 3e6);
        return C.move(peri, mu, (g.nextDouble() - 0.5) * span);
    }

    private static double eccentricity(Random g, int i) {
        return switch (i % 5) {
            case 0 -> g.nextDouble() * 0.2;
            case 1 -> g.nextDouble();
            case 2 -> 1 + (g.nextDouble() - 0.5) * 2 * C.logUniform(g, 1e-12, 1e-3);
            case 3 -> 1 + C.logUniform(g, 1e-3, 9);
            default -> 1 - C.logUniform(g, 1e-6, 0.5);
        };
    }

    @Test
    void randomSpans() {
        Random g = C.rng("r4-random");
        for (int i = 0; i < 200_000; i++) {
            double mu = i % 3 == 0 ? C.EARTH : C.logUniform(g, 1e-2, 2e20);
            double q = C.logUniform(g, 10, 1.5e13);
            double[] state = randomState(g, mu, q, eccentricity(g, i));
            double unit = Math.sqrt(q * q * q / mu);
            double dt = switch (i % 4) {
                case 0 -> g.nextDouble() * Math.min(20 * unit, 2_592_000);
                case 1 -> C.logUniform(g, 1e-6, 2_592_000);
                case 2 -> 2_592_000;
                default -> i % 8 == 3 ? C.logUniform(g, 2_592_000, 1e13) : g.nextInt(2_592_000);
            };
            compare(state, mu, g.nextBoolean() ? dt : -dt);
        }
        finish("random", 20_000, 1000);
    }

    /** Spans that end at a chosen fraction of the starting distance, on both sides of 0.3. */
    @Test
    void spansEndingNearTheThreshold() {
        Random g = C.rng("r4-threshold");
        double[] fractions = {0.05, 0.1, 0.2, 0.249, 0.25, 0.251, 0.29, 0.299, 0.2999999, 0.3 - 1e-12, 0.3,
            0.3 + 1e-12, 0.3000001, 0.301, 0.31, 0.35, 0.5, 0.9};
        for (int i = 0; i < 300; i++) {
            double mu = i % 2 == 0 ? C.EARTH : C.logUniform(g, 1, 2e20);
            double start = C.logUniform(g, 1e5, 1e11);
            double q = start * C.logUniform(g, 1e-5, 0.04);
            double e = eccentricity(g, i);
            if (e < 1) {
                e = Math.max(e, 0.99);
            }
            double[] peri = C.periapsisState(g, mu, q, e);
            double tau = C.timeToRadius(peri, mu, start);
            if (!Double.isFinite(tau) || tau > 1_200_000) {
                continue;
            }
            double[] state = C.move(peri, mu, -tau);
            for (double fraction : fractions) {
                if (fraction * start <= q) {
                    continue;
                }
                double to = C.timeToRadius(peri, mu, fraction * start);
                for (double nudge : new double[] {0, -1e-6, 1e-6}) {
                    compare(state, mu, tau - to + nudge);
                    // Past periapsis and out again to the same distance.
                    compare(state, mu, tau + to + nudge);
                }
            }
            // Past periapsis, ending far again: bound to be identical.
            compare(state, mu, 2 * tau);
            compare(state, mu, 2.5 * tau);
            compare(state, mu, tau);
        }
        finish("threshold", 500, 3000);
    }

    /** Deep passages, down to and below the minimum-distance rule. */
    @Test
    void nearRadialSpans() {
        Random g = C.rng("r4-radial");
        for (int i = 0; i < 4000; i++) {
            double mu = i % 2 == 0 ? C.EARTH : C.logUniform(g, 1, 2e20);
            double start = C.logUniform(g, 1e3, 1e11);
            double fraction = i % 3 == 0 ? 1e-6 * (1 + (g.nextDouble() - 0.5) * C.logUniform(g, 1e-12, 0.5))
                : C.logUniform(g, 1e-8, 0.2);
            double q = start * fraction;
            double e = i % 4 == 0 ? 1.0 : i % 4 == 1 ? 1 + C.logUniform(g, 1e-9, 1) : 1 - C.logUniform(g, 1e-12, 1e-2);
            double[] peri = C.periapsisState(g, mu, q, e);
            double tau = C.timeToRadius(peri, mu, start);
            if (!Double.isFinite(tau) || tau > 1_200_000) {
                continue;
            }
            double[] state = C.move(peri, mu, -tau);
            compare(state, mu, tau);
            compare(state, mu, 2 * tau);
            compare(state, mu, tau * (0.9 + 0.2 * g.nextDouble()));
            compare(state, mu, tau * g.nextDouble());
        }
        finish("near-radial", 500, 2000);
    }

    @Test
    void invalidRadialAndDiagnosticSettings() {
        Random g = C.rng("r4-invalid");
        double[] specials = {0, -0.0, 1, -1, 7e6, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
            Double.MIN_VALUE, -1e-200};
        for (int i = 0; i < 50_000; i++) {
            double[] x = new double[8];
            for (int j = 0; j < 8; j++) {
                x[j] = specials[g.nextInt(specials.length)];
            }
            compare(C.a(x[0], x[1], x[2]), C.a(x[3], x[4], x[5]), x[6], x[7], null);
        }
        // Huge magnitudes one at a time in an ordinary state. Several at once make the near-radial
        // rule of the earlier propagator take tens of seconds; CORE-01 bounds no time out of range.
        double[] extremes = {Double.MAX_VALUE, -Double.MAX_VALUE, 1e200, -1e200, 1e150};
        for (int position = 0; position < 8; position++) {
            for (double extreme : extremes) {
                double[] x = {7e6, 1, -1, -1, 7e3, 0, C.EARTH, 100};
                x[position] = extreme;
                compare(C.a(x[0], x[1], x[2]), C.a(x[3], x[4], x[5]), x[6], x[7], null);
            }
        }
        for (int i = 0; i < 2000; i++) {
            double[] r = C.a(g.nextInt(200) - 100, g.nextInt(200) - 100, g.nextInt(200) + 1);
            double k = g.nextInt(9) - 4;
            compare(r, C.a(k * r[0], k * r[1], k * r[2]), C.EARTH, g.nextInt(1000) - 500, null);
        }
        SolverSettings[] settings = {new SolverSettings(1, 0x1p-51, 1e-6), new SolverSettings(3, 0x1p-51, 1e-6),
            new SolverSettings(64, 1e-4, 1e-6), new SolverSettings(64, 0x1p-52, 1e-3),
            new SolverSettings(64, 0x1p-51, 0.5)};
        for (int i = 0; i < 10_000; i++) {
            double mu = C.EARTH;
            double q = C.logUniform(g, 1e3, 1e9);
            double[] state = randomState(g, mu, q, eccentricity(g, i));
            double dt = (g.nextDouble() - 0.5) * 2e5;
            compare(C.pos(state), C.vel(state), mu, dt, settings[i % settings.length]);
        }
        finish("invalid", 0, 0);
    }

    /** The families R3 is about, as spans of CORE-01 itself. */
    @Test
    void coastSpans() {
        Random g = C.rng("r4-coasts");
        var cases = new java.util.ArrayList<>(Coasts.farReturns());
        cases.addAll(Coasts.steep());
        cases.addAll(Coasts.hopArrivals());
        cases.addAll(Coasts.eccentric());
        cases.addAll(Coasts.nearParabolic());
        cases.addAll(Coasts.heliocentric());
        for (var c : cases) {
            compare(c.state(), c.body().mu(), 2_592_000);
            for (int i = 0; i < 100; i++) {
                compare(c.state(), c.body().mu(), g.nextDouble() * c.horizon() / 1e6);
            }
        }
        finish("coasts", 5000, 2000);
    }
}
