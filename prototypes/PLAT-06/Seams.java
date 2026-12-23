package spacemod.orbit;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Each switch of KeplerPropagator at half and double its threshold, and forced either way, over
 * seeded random in-range states. Results that move by more than a tenth of the accuracy limit
 * (without the conditioning allowance) are written to seams.csv for reference.py. Needs run.sh,
 * which makes the thresholds assignable.
 */
public final class Seams {
    record Case(double mu, StateVector s, double dt) {}

    static Vector3 unit(Random r) {
        while (true) {
            Vector3 v = new Vector3(2 * r.nextDouble() - 1, 2 * r.nextDouble() - 1, 2 * r.nextDouble() - 1);
            double n = v.norm();
            if (n > 0.1 && n <= 1) {
                return v.scale(1 / n);
            }
        }
    }

    static double logU(Random r, double lo, double hi) {
        return lo * Math.pow(hi / lo, r.nextDouble());
    }

    /** A state at distance r0 with the given speed, at the given angle from the radial direction. */
    static StateVector state(Random r, double r0, double speed, double angle) {
        Vector3 rHat = unit(r);
        Vector3 t = rHat.cross(unit(r));
        t = t.scale(1 / t.norm());
        Vector3 v = rHat.scale(Math.cos(angle) * speed);
        Vector3 w = t.scale(Math.sin(angle) * speed);
        return new StateVector(rHat.scale(r0), new Vector3(v.x() + w.x(), v.y() + w.y(), v.z() + w.z()));
    }

    static Case random(Random r, String population) {
        double mu = logU(r, bound("muLo", 1e-2), bound("muHi", 2e20));
        double r0 = logU(r, bound("r0Lo", 10), bound("r0Hi", 1.5e13));
        double escape = Math.sqrt(2 * mu / r0);
        double crossing = Math.sqrt(r0 * r0 * r0 / mu); // the time scale at the start
        double dt = (r.nextBoolean() ? 1 : -1) * Math.min(30 * 86400.0,
                r.nextBoolean() ? crossing * logU(r, 1e-4, 1e3) : logU(r, 1e-3, 30 * 86400.0));
        double angle = r.nextDouble() * Math.PI;
        double speed;
        switch (population) {
            case "general" -> speed = escape * logU(r, 0.05, 3);
            case "near-circular-or-parabolic" -> {
                speed = escape * (r.nextBoolean() ? Math.sqrt(0.5) : 1.0)
                        * (1 + (r.nextBoolean() ? 1 : -1) * logU(r, 1e-12, 0.1));
                if (r.nextBoolean()) {
                    angle = Math.PI / 2 + (r.nextBoolean() ? 1 : -1) * logU(r, 1e-9, 0.5);
                }
            }
            case "near-radial" -> {
                speed = escape * logU(r, 0.05, 3);
                double off = logU(r, 1e-6, 0.3);
                angle = r.nextBoolean() ? Math.PI - off : off;
            }
            default -> throw new IllegalArgumentException(population);
        }
        return new Case(mu, state(r, r0, speed, angle), dt);
    }

    static double bound(String name, double value) {
        return Double.parseDouble(System.getProperty(name, Double.toString(value)));
    }

    static final Map<String, Runnable> VARIANTS = new LinkedHashMap<>();
    static Runnable shipped;

    static void variants() {
        double ratio = KeplerPropagator.RESTART_RATIO;
        double cancel = KeplerPropagator.restartCancellation;
        double increment = KeplerPropagator.INCREMENT_FORM_LIMIT;
        double gain = KeplerPropagator.ANOMALY_FORM_GAIN;
        double refine = KeplerPropagator.REFINE_ULPS;
        double sensitivity = KeplerPropagator.TIMING_SENSITIVITY;
        double n = KeplerPropagator.N;
        shipped = () -> {
            KeplerPropagator.RESTART_RATIO = ratio;
            KeplerPropagator.restartCancellation = cancel;
            KeplerPropagator.INCREMENT_FORM_LIMIT = increment;
            KeplerPropagator.ANOMALY_FORM_GAIN = gain;
            KeplerPropagator.REFINE_ULPS = refine;
            KeplerPropagator.TIMING_SENSITIVITY = sensitivity;
            KeplerPropagator.N = n;
        };
        VARIANTS.put("RESTART_RATIO/2", () -> KeplerPropagator.RESTART_RATIO = ratio / 2);
        VARIANTS.put("RESTART_RATIO*2", () -> KeplerPropagator.RESTART_RATIO = ratio * 2);
        VARIANTS.put("RESTART_RATIO=0", () -> KeplerPropagator.RESTART_RATIO = 0);
        VARIANTS.put("restartCancellation/2", () -> KeplerPropagator.restartCancellation = cancel / 2);
        VARIANTS.put("restartCancellation*2", () -> KeplerPropagator.restartCancellation = cancel * 2);
        VARIANTS.put("restartCancellation=inf",
                () -> KeplerPropagator.restartCancellation = Double.POSITIVE_INFINITY);
        VARIANTS.put("INCREMENT_FORM_LIMIT/2", () -> KeplerPropagator.INCREMENT_FORM_LIMIT = increment / 2);
        VARIANTS.put("INCREMENT_FORM_LIMIT*2", () -> KeplerPropagator.INCREMENT_FORM_LIMIT = increment * 2);
        VARIANTS.put("INCREMENT_FORM_LIMIT=0", () -> KeplerPropagator.INCREMENT_FORM_LIMIT = 0);
        VARIANTS.put("INCREMENT_FORM_LIMIT=inf",
                () -> KeplerPropagator.INCREMENT_FORM_LIMIT = Double.POSITIVE_INFINITY);
        VARIANTS.put("ANOMALY_FORM_GAIN/2", () -> KeplerPropagator.ANOMALY_FORM_GAIN = gain / 2);
        VARIANTS.put("ANOMALY_FORM_GAIN*2", () -> KeplerPropagator.ANOMALY_FORM_GAIN = gain * 2);
        VARIANTS.put("ANOMALY_FORM_GAIN=inf",
                () -> KeplerPropagator.ANOMALY_FORM_GAIN = Double.POSITIVE_INFINITY);
        VARIANTS.put("REFINE_ULPS/2", () -> KeplerPropagator.REFINE_ULPS = refine / 2);
        VARIANTS.put("REFINE_ULPS*2", () -> KeplerPropagator.REFINE_ULPS = refine * 2);
        VARIANTS.put("TIMING_SENSITIVITY/2", () -> KeplerPropagator.TIMING_SENSITIVITY = sensitivity / 2);
        VARIANTS.put("TIMING_SENSITIVITY*2", () -> KeplerPropagator.TIMING_SENSITIVITY = sensitivity * 2);
        VARIANTS.put("TIMING_SENSITIVITY=inf",
                () -> KeplerPropagator.TIMING_SENSITIVITY = Double.POSITIVE_INFINITY);
        VARIANTS.put("N=2", () -> KeplerPropagator.N = 2);
        VARIANTS.put("N=10", () -> KeplerPropagator.N = 10);
    }

    static String csv(StateVector s) {
        Vector3 r = s.position();
        Vector3 v = s.velocity();
        return r.x() + "," + r.y() + "," + r.z() + "," + v.x() + "," + v.y() + "," + v.z();
    }

    public static void main(String[] args) throws IOException {
        int count = Integer.getInteger("count", 100000);
        Path file = Path.of(System.getProperty("file"));
        int keep = 12; // rows written per variant and population: those that move furthest
        variants();
        KeplerPropagator.recordChecks = true;
        KeplerPropagator k = new KeplerPropagator(new SolverSettings(
                Integer.getInteger("maxIterations", 64), 0x1p-51, 1e-6));
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file))) {
            for (String population : System.getProperty("populations",
                    "general,near-circular-or-parabolic,near-radial").split(",")) {
                Random random = new Random(Long.getLong("seed", 20261223L));
                int evaluated = 0;
                Map<String, Integer> failures = new TreeMap<>();
                double[] checks = new double[5];
                double lagrange = 0;
                int iterations = 0;
                long bisections = 0;
                long total = 0;
                int undecided = 0;
                Map<String, int[]> moved = new LinkedHashMap<>(); // moved > 0.1 limit, > limit, outcome changed
                Map<String, Double> worst = new LinkedHashMap<>();
                Map<String, Integer> variantIterations = new LinkedHashMap<>();
                Map<String, TreeMap<Double, String>> rows = new LinkedHashMap<>();
                for (String name : VARIANTS.keySet()) {
                    moved.put(name, new int[3]);
                    worst.put(name, 0.0);
                    variantIterations.put(name, 0);
                    rows.put(name, new TreeMap<>());
                }
                List<String> sample = new ArrayList<>();
                while (evaluated < count) {
                    Case c = random(random, population);
                    shipped.run();
                    PropagationResult a = k.propagate(c.s(), c.mu(), c.dt());
                    if (a instanceof PropagationResult.Failure f) {
                        if (f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE) {
                            continue;
                        }
                        if (!(Vector3.ZERO.equals(c.s().position()))) {
                            failures.merge(f.reason() + ": " + f.message(), 1, Integer::sum);
                        }
                        evaluated++;
                        if (f.reason() == FailureReason.SOLVER_NOT_CONVERGED && Boolean.getBoolean("showFailures")) {
                            System.out.println("   not converged: mu,r,v,dt = " + c.mu() + "," + csv(c.s()) + "," + c.dt());
                        }
                        continue;
                    }
                    PropagationResult.Success s = (PropagationResult.Success) a;
                    if (!s.diagnostics().accuracyGuaranteed()) {
                        continue;
                    }
                    evaluated++;
                    double[] ratios = KeplerPropagator.LAST_CHECKS.get();
                    for (int i = 0; i < 5; i++) {
                        checks[i] = Math.max(checks[i], ratios[i]);
                    }
                    lagrange = Math.max(lagrange, s.diagnostics().lagrangeIdentityResidual());
                    iterations = Math.max(iterations, s.diagnostics().iterations());
                    bisections += s.diagnostics().bisections();
                    total += s.diagnostics().iterations();
                    if (NearRadialClassifier.classify(c.s().position(), c.s().velocity(), c.mu(), 1e-6, c.dt())
                            == NearRadialClassifier.Result.OUTSIDE_UNDECIDED) {
                        undecided++;
                    }
                    String inputs = c.mu() + "," + csv(c.s()) + "," + c.dt();
                    if (evaluated % Math.max(1, count / Integer.getInteger("samples", 100)) == 0) {
                        sample.add(population + ",sample," + inputs + "," + csv(s.state()) + "," + csv(s.state()));
                    }
                    double period = s.diagnostics().conic() == Conic.ELLIPTIC
                            ? 2 * Math.PI / Math.sqrt(c.mu()) * Math.pow(
                                    2 / c.s().position().norm() - c.s().velocity().dot(c.s().velocity()) / c.mu(), -1.5)
                            : Double.NaN;
                    AccuracyLimits limits = AccuracyLimits.of(c.s(), s.state(), c.mu(), c.dt(), period);
                    for (Map.Entry<String, Runnable> variant : VARIANTS.entrySet()) {
                        if (Boolean.getBoolean("noVariants")) {
                            break;
                        }
                        shipped.run();
                        variant.getValue().run();
                        PropagationResult b = k.propagate(c.s(), c.mu(), c.dt());
                        int[] tally = moved.get(variant.getKey());
                        if (!(b instanceof PropagationResult.Success t)) {
                            tally[2]++;
                            continue;
                        }
                        variantIterations.merge(variant.getKey(), t.diagnostics().iterations(), Math::max);
                        double ratio = Math.max(
                                t.state().position().minus(s.state().position()).norm() / limits.position(),
                                t.state().velocity().minus(s.state().velocity()).norm() / limits.velocity());
                        if (ratio > 0.1) {
                            tally[0]++;
                            TreeMap<Double, String> furthest = rows.get(variant.getKey());
                            furthest.put(ratio, population + "," + variant.getKey() + "," + inputs + ","
                                    + csv(s.state()) + "," + csv(t.state()));
                            if (furthest.size() > keep) {
                                furthest.pollFirstEntry();
                            }
                        }
                        if (ratio > 1) {
                            tally[1]++;
                        }
                        worst.merge(variant.getKey(), ratio, Math::max);
                    }
                }
                sample.forEach(out::println);
                rows.values().forEach(furthest -> furthest.values().forEach(out::println));
                System.out.printf("== %s: %d in-range cases; failures %s%n", population, evaluated, failures);
                System.out.printf("   largest check ratios (1 fails): energy %.2e, momentum %.2e, radius %.2e, "
                        + "radial velocity %.2e, Kepler %.2e; largest |f.g'-f'.g-1| %.2e%n",
                        checks[0], checks[1], checks[2], checks[3], checks[4], lagrange);
                System.out.printf("   iterations max %d, mean %.2f, bisections per call %.3f; classifier undecided %d%n",
                        iterations, (double) total / evaluated, (double) bisections / evaluated, undecided);
                for (String name : VARIANTS.keySet()) {
                    int[] tally = moved.get(name);
                    System.out.printf("   %-26s moved >0.1 limit %6d, >limit %6d, no success %5d, "
                            + "largest move %.3g limits, max iterations %d%n",
                            name, tally[0], tally[1], tally[2], worst.get(name), variantIterations.get(name));
                }
            }
        }
    }
}
