package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.HopCoast;

/** Expected coasting states, from core's shared function, which R3 names. */
public final class Coast {
    private Coast() {}

    public static final long HOP = HopCoast.HOP_MICROS;
    public static final long SECOND = 1_000_000L;
    public static final long TICK = 50_000L;
    private static final BodyCatalog CATALOG = new BodyCatalog();

    public static double mu(String body) {
        return CATALOG.body(body).mu();
    }

    static AstroState state(String body, long t, double[] s) {
        return new AstroState(body, t, Rec.vector(s));
    }

    public static double[] six(AstroState a) {
        var p = a.state().position();
        var v = a.state().velocity();
        return new double[] {p.x(), p.y(), p.z(), v.x(), v.y(), v.z()};
    }

    public static CoastResult.Success stateAt(AstroState anchor, long t) {
        CoastResult r = HopCoast.stateAt(anchor, mu(anchor.body()), t);
        if (r instanceof CoastResult.Success s) {
            return s;
        }
        throw new AssertionError("suite case has no state: " + anchor + " at " + t + ": " + r);
    }

    public static CoastResult.Success reanchor(AstroState anchor, long t) {
        return (CoastResult.Success) HopCoast.reanchor(anchor, mu(anchor.body()), t);
    }

    static double[] circular(double mu, double radius) {
        return new double[] {radius, 0, 0, 0, Math.sqrt(mu / radius), 0};
    }

    /**
     * R3 and R6: the record's trajectory is a re-anchoring of {@code origin}, its state is bit for
     * bit what HopCoast gives for that origin, and state_guaranteed follows R6.
     */
    public static void assertCoasting(AstroState origin, Rec record) {
        assertEquals(origin.body(), record.body(), "body");
        long t = record.time();
        long anchorTime = record.anchorTime();
        assertEquals(0, (anchorTime - origin.t()) % HOP, "anchor moved by something other than whole hops");
        assertFalse(anchorTime < origin.t() || anchorTime > t, "anchor time " + anchorTime);
        assertArrayEquals(six(stateAt(origin, anchorTime).state()), record.anchorState(), 0.0, "anchor_state");
        assertArrayEquals(six(stateAt(origin, t).state()), record.state(), 0.0, "state at " + t);
        boolean guaranteed = !record.accuracyLost()
                && stateAt(record.anchor(), t).accuracyGuaranteed();
        assertEquals(guaranteed, record.stateGuaranteed(), "state_guaranteed at " + t);
    }
}
