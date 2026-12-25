package spacemod.trajectory;

import core14.StandInTrajectory;
import java.util.Optional;
import java.util.OptionalDouble;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;

/** CORE-14 R5 and R6 by the verifier, in front of core's class when the suite is validated. */
public final class KeplerCoast implements Trajectory {
    public static final long HOP_MICROS = 2_592_000_000_000L;
    public static final String MODEL = "spacemod:kepler-coast";

    private final AstroState anchor;
    private final double mu;
    private final boolean lost;
    private final Coast coast;
    private final StandInTrajectory exact;

    public KeplerCoast(BodyCatalog catalog, AstroState anchor, boolean accuracyLost) {
        this.anchor = anchor;
        this.mu = catalog.body(anchor.body()).mu();
        this.lost = accuracyLost;
        this.coast = Coast.of(anchor, mu);
        this.exact = StandInTrajectory.of(anchor, mu);
    }

    public AstroState anchor() {
        return anchor;
    }

    public StandInTrajectory exact() {
        return exact;
    }

    @Override
    public long start() {
        return anchor.t();
    }

    @Override
    public Segment segment(long t) {
        if (t < anchor.t()) {
            throw new IllegalArgumentException("before the start");
        }
        return new Segment(anchor.t(), Long.MAX_VALUE, anchor.body(), mu, MODEL, true, Segment.Cause.ANCHOR);
    }

    @Override
    public TrajectoryResult at(long t) {
        if (t < anchor.t()) {
            throw new IllegalArgumentException("before the start");
        }
        if (coast.at(t) instanceof CoastResult.Success s) {
            return new TrajectoryResult.Success(s.state(), OptionalDouble.empty(), !lost && s.accuracyGuaranteed());
        }
        return new TrajectoryResult.Failure(((CoastResult.Failure) coast.at(t)).reason().name());
    }

    @Override
    public Optional<Bound> bound(long from, long to) {
        if (from < anchor.t() || to < from) {
            throw new IllegalArgumentException("interval");
        }
        if (!(at(from) instanceof TrajectoryResult.Success) || !(at(to) instanceof TrajectoryResult.Success)) {
            return Optional.empty();
        }
        double[] shell = exact.shell(from, to);
        return Optional.of(new Bound(shell[0] * (1 - 1e-9), shell[1] * (1 + 1e-9), 0, 4000 * 0x1p-53 * shell[1]));
    }
}
