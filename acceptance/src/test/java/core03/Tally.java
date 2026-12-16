package core03;

import static org.junit.jupiter.api.Assertions.fail;

import core03.Exact.PV;
import core03.Exact.Q;
import core03.Exact.V;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import spacemod.frames.Rotation;
import spacemod.orbit.Vector3;

/** Collects the checks of one row of seeded cases and fails with exact inputs for the worst ones. */
final class Tally {
    private final String id;
    private int checks;
    private int failures;
    private double worst;
    private String worstCase = "none";
    private final List<String> samples = new ArrayList<>();

    Tally(String id) {
        this.id = id;
    }

    /** Checks |observed - expected| <= bound + floor. */
    void vector(int caseNo, String what, Object inputs, V expected, Vector3 observed, BigDecimal bound) {
        checks++;
        if (!observed.isFinite()) {
            record(caseNo, what, inputs, expected, observed, "finite result required", Double.POSITIVE_INFINITY);
            return;
        }
        BigDecimal limit = Exact.add(bound, Exact.FLOOR);
        BigDecimal error = V.of(observed).minus(expected).norm();
        double ratio = Exact.div(error, limit).doubleValue();
        if (ratio > worst) {
            worst = ratio;
            worstCase = "case " + caseNo + " " + what;
        }
        if (error.compareTo(limit) > 0) {
            record(caseNo, what, inputs, expected, observed,
                    "error " + error.doubleValue() + ", tolerance " + limit.doubleValue(), ratio);
        }
    }

    void state(int caseNo, Object inputs, PV expected, Vector3 position, Vector3 velocity,
               BigDecimal positionBound, BigDecimal velocityBound) {
        vector(caseNo, "position", inputs, expected.r(), position, positionBound);
        vector(caseNo, "velocity", inputs, expected.v(), velocity, velocityBound);
    }

    void angle(int caseNo, Object inputs, Q expected, Rotation observed, double bound) {
        checks++;
        double error = Exact.angle(expected, Q.of(observed));
        double ratio = error / bound;
        if (ratio > worst) {
            worst = ratio;
            worstCase = "case " + caseNo;
        }
        if (!(error <= bound)) {
            record(caseNo, "rotation", inputs, expected, observed,
                    "angle error " + error + " rad, tolerance " + bound + " rad", ratio);
        }
    }

    /** Checks |observed - expected| <= tolerance, with no floor (round trips). */
    void within(int caseNo, String what, Object inputs, Vector3 expected, Vector3 observed, double tolerance) {
        checks++;
        V e = V.of(expected);
        double error = V.of(observed).minus(e).norm().doubleValue();
        double ratio = error / tolerance;
        if (ratio > worst) {
            worst = ratio;
            worstCase = "case " + caseNo + " " + what;
        }
        if (!(error <= tolerance)) {
            record(caseNo, what, inputs, expected, observed, "error " + error + ", tolerance " + tolerance, ratio);
        }
    }

    void error(int caseNo, Object inputs, Throwable t) {
        checks++;
        record(caseNo, "exception", inputs, "a result", t, "unexpected exception", Double.POSITIVE_INFINITY);
    }

    private void record(int caseNo, String what, Object inputs, Object expected, Object observed,
                        String measure, double ratio) {
        failures++;
        if (samples.size() < 5) {
            samples.add(id + " case " + caseNo + " [" + what + "] inputs: " + inputs
                    + "\n    expected " + expected + "\n    observed " + observed
                    + "\n    " + measure + " (error/tolerance " + ratio + ")");
        }
    }

    void finish() {
        String summary = id + ": " + checks + " checks, " + failures + " failed, worst error/tolerance "
                + worst + " (" + worstCase + ")";
        System.out.println(summary);
        if (checks == 0) {
            fail(id + ": no checks ran");
        }
        if (failures > 0) {
            fail(summary + "\n" + String.join("\n", samples));
        }
    }
}
