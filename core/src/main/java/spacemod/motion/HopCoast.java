package spacemod.motion;

import java.util.Objects;
import spacemod.frames.AstroState;
import spacemod.orbit.PropagationResult;

/**
 * Deprecated: use {@link Coast}, whose error does not grow with time. Nothing in the engine or the
 * mod uses this class since CORE-14. It stays, unchanged, so that existing code compiles; it is not
 * marked with the annotation because some of that code treats warnings as errors.
 *
 * <p>Unpowered two-body motion from an anchored state, by the former 30-day hop rule
 * (CORE-11 R5.1). The anchor only ever moves by whole hops, so it stays on the grid
 * {@code t0 + k * HOP_MICROS} and the state at a later time is the same, bit for bit, whichever
 * anchor on that grid it is computed from.
 */
public final class HopCoast {
    public static final long HOP_MICROS = 2_592_000_000_000L;

    private HopCoast() {}

    /**
     * The anchor moved by as many whole hops as lie strictly before {@code t}.
     *
     * @throws ArithmeticException if {@code t - anchor.t()} overflows a {@code long}
     */
    public static CoastResult reanchor(AstroState anchor, double mu, long t) {
        Objects.requireNonNull(anchor, "anchor");
        // No hop below can then overflow: each stays before t.
        Math.subtractExact(t, anchor.t());
        AstroState from = anchor;
        boolean guaranteed = true;
        while (t - from.t() > HOP_MICROS) {
            CoastResult hop = propagate(from, mu, from.t() + HOP_MICROS);
            if (!(hop instanceof CoastResult.Success success)) {
                return hop;
            }
            guaranteed &= success.accuracyGuaranteed();
            from = success.state();
        }
        return new CoastResult.Success(from, guaranteed);
    }

    /**
     * The state at universe time {@code t}.
     *
     * @throws ArithmeticException if {@code t - anchor.t()} overflows a {@code long}
     */
    public static CoastResult stateAt(AstroState anchor, double mu, long t) {
        CoastResult base = reanchor(anchor, mu, t);
        if (!(base instanceof CoastResult.Success from) || from.state().t() == t) {
            return base;
        }
        CoastResult end = propagate(from.state(), mu, t);
        if (!(end instanceof CoastResult.Success success)) {
            return end;
        }
        return new CoastResult.Success(success.state(),
                from.accuracyGuaranteed() && success.accuracyGuaranteed());
    }

    private static CoastResult propagate(AstroState from, double mu, long to) {
        PropagationResult result =
                ExactPropagation.propagate(from.state(), mu, to - from.t());
        if (result instanceof PropagationResult.Failure failure) {
            return new CoastResult.Failure(failure.reason(), failure.message());
        }
        PropagationResult.Success success = (PropagationResult.Success) result;
        return new CoastResult.Success(new AstroState(from.body(), to, success.state()),
                success.diagnostics().accuracyGuaranteed());
    }
}
