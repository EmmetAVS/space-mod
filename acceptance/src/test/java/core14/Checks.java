package core14;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import spacemod.motion.CoastResult;
import spacemod.orbit.FailureReason;

/** R1 to R3 at one instant, and the bookkeeping of failures and largest errors. */
final class Checks {
    private Checks() {}

    /** Collects failures; the message shows the first few. */
    static final class Failures {
        private final List<String> first = new ArrayList<>();
        private long count;

        synchronized void add(String message) {
            if (count++ < 12) {
                first.add(message);
            }
        }

        synchronized long count() {
            return count;
        }

        synchronized void check(String what) {
            if (count > 0) {
                fail(what + ": " + count + " failures, the first:\n  " + String.join("\n  ", first));
            }
        }
    }

    /** The largest error found, as a fraction of its limit. */
    static final class Worst {
        double position;
        double velocity;
        long count;
        String where = "";

        synchronized void add(Measure m) {
            count++;
            if (m.worst() > Math.max(position, velocity)) {
                where = m.text();
            }
            position = Math.max(position, m.position());
            velocity = Math.max(velocity, m.velocity());
        }
    }

    record Measure(double position, double velocity, String text) {
        double worst() {
            return Math.max(position, velocity);
        }
    }

    /**
     * Checks a supported coast at one instant: whether it must fail, the flag, and R2's limits.
     * Returns the errors as fractions of the limits, or null where R2 sets none.
     */
    static Measure supported(Orbit o, long t0, long t, CoastResult got, Failures bad) {
        String where = Paths.describe(o) + " from " + t0 + " to " + t + " us";
        java.math.BigInteger micros = java.math.BigInteger.valueOf(t).subtract(java.math.BigInteger.valueOf(t0));
        if (t != t0) {
            Big close = o.tooClose(micros.signum());
            if (close != null) {
                // Positive once the exact motion has been too close.
                double late = Orbit.seconds(micros).sub(close).mul(micros.signum()).value();
                if (late > 1e-3) {
                    if (!(got instanceof CoastResult.Failure f && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE)) {
                        bad.add("R1: expected UNSUPPORTED_MIN_DISTANCE, " + late + " s after it is due, got " + got
                            + ": " + where);
                    }
                    return null;
                }
                if (late > -1e-3 && got instanceof CoastResult.Failure f
                        && f.reason() == FailureReason.UNSUPPORTED_MIN_DISTANCE) {
                    return null;
                }
            }
        }
        if (!(got instanceof CoastResult.Success s)) {
            bad.add("R1: a supported coast failed: " + got + ": " + where);
            return null;
        }
        if (!s.accuracyGuaranteed()) {
            bad.add("R3: accuracyGuaranteed is false for a supported coast: " + where);
        }
        if (s.state().t() != t) {
            bad.add("R1: state at " + s.state().t() + ": " + where);
        }
        double[] x = Paths.six(s.state().state());
        for (double c : x) {
            if (!Double.isFinite(c)) {
                bad.add("not finite: " + where);
                return null;
            }
        }
        Orbit.State exact = o.at(micros);
        if (!o.limited(exact)) {
            return null;
        }
        double dr = Orbit.error(exact.r(), x, 0);
        double dv = Orbit.error(exact.v(), x, 3);
        double lr = o.positionLimit(exact);
        double lv = o.velocityLimit(exact);
        Measure m = new Measure(dr / lr, dv / lv, dr + " m (limit " + lr + "), " + dv + " m/s (limit " + lv + "): " + where);
        if (!(m.worst() <= 1)) {
            bad.add("R2: " + m.text());
        }
        return m;
    }

    static void report(String name, String text) {
        try {
            Path dir = Path.of(System.getProperty("core14.reportDir",
                System.getProperty("acceptance.reportDir", "build/reports") + "/core14"));
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(name), text.endsWith("\n") ? text : text + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
