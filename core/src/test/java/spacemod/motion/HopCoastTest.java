package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.orbit.FailureReason;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** CORE-11 R5.1. */
@SuppressWarnings("deprecation") // the former 30-day hops
class HopCoastTest {
    private static final double MU = 3.98600435507e14;
    private static final long HOP = HopCoast.HOP_MICROS;
    private static final AstroState ANCHOR = new AstroState("spacemod:earth", 7, new StateVector(
            new Vector3(6_771_008.8, 0, 0), new Vector3(0, 6750, 3650)));

    private static AstroState propagated(AstroState from, long to) {
        return new AstroState(from.body(), to, ((PropagationResult.Success) ExactPropagation
                .propagate(from.state(), MU, to - from.t())).state());
    }

    private static CoastResult.Success success(CoastResult result) {
        return assertInstanceOf(CoastResult.Success.class, result);
    }

    @Test
    void movesByWholeHopsAndPropagatesTheRest() {
        AstroState first = propagated(ANCHOR, ANCHOR.t() + HOP);
        AstroState second = propagated(first, ANCHOR.t() + 2 * HOP);
        assertEquals(ANCHOR, success(HopCoast.reanchor(ANCHOR, MU, ANCHOR.t() + HOP)).state());
        assertEquals(first, success(HopCoast.reanchor(ANCHOR, MU, ANCHOR.t() + HOP + 1)).state());
        assertEquals(first, success(HopCoast.reanchor(ANCHOR, MU, ANCHOR.t() + 2 * HOP)).state());
        long t = ANCHOR.t() + 2 * HOP + 12_345_677;
        assertEquals(propagated(second, t), success(HopCoast.stateAt(ANCHOR, MU, t)).state());
        assertEquals(propagated(first, ANCHOR.t() + 2 * HOP),
                success(HopCoast.stateAt(ANCHOR, MU, ANCHOR.t() + 2 * HOP)).state());
        assertEquals(ANCHOR, success(HopCoast.stateAt(ANCHOR, MU, ANCHOR.t())).state());
        assertEquals(propagated(ANCHOR, -5), success(HopCoast.stateAt(ANCHOR, MU, -5)).state());
        assertTrue(success(HopCoast.stateAt(ANCHOR, MU, t)).accuracyGuaranteed());
    }

    @Test
    void theFlagCoversEveryPropagationUsed() {
        assertTrue(success(HopCoast.reanchor(ANCHOR, 1e-3, ANCHOR.t())).accuracyGuaranteed());
        // mu below CORE-01's range: every span is unguaranteed.
        assertFalse(success(HopCoast.stateAt(ANCHOR, 1e-3, 100)).accuracyGuaranteed());
        assertFalse(success(HopCoast.reanchor(ANCHOR, 1e-3, HOP + 100)).accuracyGuaranteed());
    }

    @Test
    void failuresAndOverflow() {
        AstroState radial = new AstroState("spacemod:earth", 0,
                new StateVector(new Vector3(7e6, 0, 0), new Vector3(100, 0, 0)));
        for (CoastResult result : new CoastResult[] {HopCoast.stateAt(radial, MU, 5),
                HopCoast.stateAt(radial, MU, 3 * HOP), HopCoast.reanchor(radial, MU, 3 * HOP)}) {
            assertEquals(FailureReason.UNSUPPORTED_RADIAL,
                    assertInstanceOf(CoastResult.Failure.class, result).reason());
        }
        AstroState early = new AstroState("spacemod:earth", -2, ANCHOR.state());
        assertThrows(ArithmeticException.class,
                () -> HopCoast.stateAt(early, MU, Long.MAX_VALUE));
        assertThrows(ArithmeticException.class,
                () -> HopCoast.reanchor(early, MU, Long.MAX_VALUE));
        assertThrows(NullPointerException.class, () -> HopCoast.stateAt(null, MU, 0));
    }
}
