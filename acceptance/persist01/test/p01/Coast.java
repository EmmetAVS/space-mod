package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;

/** Expected coasting states, from core's shared function, which R3 names (CORE-14 R5). */
public final class Coast {
    private Coast() {}

    /** Thirty days, at which builds before CORE-14 replaced the saved state. */
    public static final long HOP = 2_592_000_000_000L;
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
        CoastResult r = spacemod.motion.Coast.of(anchor, mu(anchor.body())).at(t);
        if (r instanceof CoastResult.Success s) {
            return s;
        }
        throw new AssertionError("suite case has no state: " + anchor + " at " + t + ": " + r);
    }

    static double[] circular(double mu, double radius) {
        return new double[] {radius, 0, 0, 0, Math.sqrt(mu / radius), 0};
    }

    /**
     * R3 and R6: the record's anchor is still {@code origin} (CORE-14 R4), its state is bit for bit
     * what core's Coast gives for that origin, and state_guaranteed follows R6.
     */
    public static void assertCoasting(AstroState origin, Rec record) {
        assertEquals(origin.body(), record.body(), "body");
        long t = record.time();
        assertEquals(origin.t(), record.anchorTime(), "anchor time");
        assertArrayEquals(six(origin), record.anchorState(), 0.0, "anchor_state");
        assertArrayEquals(six(stateAt(origin, t).state()), record.state(), 0.0, "state at " + t);
        boolean guaranteed = !record.accuracyLost()
                && stateAt(record.anchor(), t).accuracyGuaranteed();
        assertEquals(guaranteed, record.stateGuaranteed(), "state_guaranteed at " + t);
    }
}
