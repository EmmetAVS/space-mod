package spacemod.orbit.cli;

import java.io.PrintStream;
import java.util.Locale;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.Invariants;
import spacemod.orbit.KeplerPropagator;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.SolverSettings;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * Command-line front end for {@link KeplerPropagator}. Prints exactly one line of JSON.
 *
 * <pre>
 * --mu M --r x,y,z --v x,y,z --dt T
 *     [--max-iterations N] [--tolerance T] [--min-distance-fraction F]
 * </pre>
 *
 * <p>Exit code 0 on success, 2 when the propagation fails (the JSON is still printed), 64 on
 * argument errors (usage on stderr). Numbers use {@link Double#toString}, which round-trips.
 */
public final class PropagateCli {

    static final int EXIT_OK = 0;
    static final int EXIT_FAILURE = 2;
    static final int EXIT_USAGE = 64;

    private static final String USAGE = "usage: propagate --mu M --r x,y,z --v x,y,z --dt T "
            + "[--max-iterations N] [--tolerance T] [--min-distance-fraction F]";

    private PropagateCli() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        Double mu = null;
        Double dt = null;
        Vector3 r = null;
        Vector3 v = null;
        SolverSettings d = SolverSettings.DEFAULT;
        int maxIterations = d.maxIterations();
        double tolerance = d.relativeTolerance();
        double minFraction = d.minimumDistanceFraction();
        try {
            for (int i = 0; i < args.length; i++) {
                String key = args[i];
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("missing value for " + key);
                }
                String value = args[++i];
                switch (key) {
                    case "--mu" -> mu = number(value);
                    case "--dt" -> dt = number(value);
                    case "--r" -> r = vector(value);
                    case "--v" -> v = vector(value);
                    case "--max-iterations" -> maxIterations = Integer.parseInt(value.trim());
                    case "--tolerance" -> tolerance = number(value);
                    case "--min-distance-fraction" -> minFraction = number(value);
                    default -> throw new IllegalArgumentException("unknown option " + key);
                }
            }
            if (mu == null || dt == null || r == null || v == null) {
                throw new IllegalArgumentException("--mu, --r, --v and --dt are required");
            }
            SolverSettings settings = new SolverSettings(maxIterations, tolerance, minFraction);
            PropagationResult result = new KeplerPropagator(settings)
                    .propagate(new StateVector(r, v), mu, dt);
            out.println(toJson(result));
            return result instanceof PropagationResult.Success ? EXIT_OK : EXIT_FAILURE;
        } catch (IllegalArgumentException e) {
            err.println("error: " + e.getMessage());
            err.println(USAGE);
            return EXIT_USAGE;
        }
    }

    private static double number(String s) {
        return Double.parseDouble(s.trim());
    }

    private static Vector3 vector(String s) {
        String[] p = s.split(",", -1);
        if (p.length != 3) {
            throw new IllegalArgumentException("expected x,y,z but got " + s);
        }
        return new Vector3(number(p[0]), number(p[1]), number(p[2]));
    }

    static String toJson(PropagationResult result) {
        StringBuilder b = new StringBuilder(512).append('{');
        Diagnostics d = result.diagnostics();
        if (result instanceof PropagationResult.Success ok) {
            field(b, "status").append("\"SUCCESS\",");
            field(b, "failureReason").append("null,");
            field(b, "message").append("null,");
            field(b, "elapsedTime").append(num(ok.elapsedTime())).append(',');
            field(b, "position").append(vec(ok.state().position())).append(',');
            field(b, "velocity").append(vec(ok.state().velocity())).append(',');
        } else {
            PropagationResult.Failure f = (PropagationResult.Failure) result;
            field(b, "status").append("\"FAILURE\",");
            field(b, "failureReason").append(str(f.reason().name())).append(',');
            field(b, "message").append(str(f.message())).append(',');
            field(b, "elapsedTime").append("null,");
            field(b, "position").append("null,");
            field(b, "velocity").append("null,");
        }
        field(b, "diagnostics").append('{');
        field(b, "algorithm").append(str(d.algorithm())).append(',');
        field(b, "settings").append('{');
        field(b, "maxIterations").append(d.settings().maxIterations()).append(',');
        field(b, "relativeTolerance").append(num(d.settings().relativeTolerance())).append(',');
        field(b, "minimumDistanceFraction")
                .append(num(d.settings().minimumDistanceFraction())).append("},");
        field(b, "iterations").append(d.iterations()).append(',');
        field(b, "bisections").append(d.bisections()).append(',');
        field(b, "revolutionsSkipped").append(d.revolutionsSkipped()).append(',');
        field(b, "conic").append(d.conic() == null ? "null" : str(d.conic().name())).append(',');
        field(b, "keplerResidualSeconds").append(num(d.keplerResidualSeconds())).append(',');
        field(b, "lagrangeIdentityResidual").append(num(d.lagrangeIdentityResidual()))
                .append(',');
        field(b, "initial").append(inv(d.initial())).append(',');
        field(b, "final").append(inv(d.finalInvariants())).append(',');
        field(b, "energyDrift").append(num(d.energyDrift())).append(',');
        field(b, "angularMomentumDrift").append(num(d.angularMomentumDrift())).append(',');
        field(b, "minimumDistanceInSpan").append(num(d.minimumDistanceInSpan())).append(',');
        field(b, "accuracyGuaranteed").append(d.accuracyGuaranteed());
        return b.append("}}").toString();
    }

    private static StringBuilder field(StringBuilder b, String name) {
        return b.append('"').append(name).append("\":");
    }

    /** JSON has no NaN or infinities; those are written as null. */
    private static String num(double x) {
        return Double.isFinite(x) ? Double.toString(x) : "null";
    }

    private static String vec(Vector3 v) {
        return "[" + num(v.x()) + "," + num(v.y()) + "," + num(v.z()) + "]";
    }

    private static String inv(Invariants i) {
        if (i == null) {
            return "null";
        }
        return "{\"specificEnergy\":" + num(i.specificEnergy()) + ",\"angularMomentum\":"
                + vec(i.angularMomentum()) + "}";
    }

    private static String str(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
    }
}
