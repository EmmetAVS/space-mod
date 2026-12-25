package spacemod.trajectory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;
import spacemod.orbit.Diagnostics;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.orbit.LongCoast;

/** CORE-14 prototype of KeplerCoast: one segment, from the prepared orbit. Replaces the real class. */
public final class KeplerCoast implements Trajectory {
    public static final String MODEL = "spacemod:kepler-coast";
    private final String body;
    private final double mu;
    private final AstroState anchor;
    private final boolean good;
    public final LongCoast path;

    public KeplerCoast(BodyCatalog catalog, AstroState anchor, boolean accuracyLost) {
        this.anchor = anchor;
        body = anchor.body();
        mu = catalog.body(body).mu();
        path = new LongCoast(anchor.state(), mu);
        good = !accuracyLost;
    }

    public AstroState anchor() {
        return anchor;
    }

    @Override
    public long start() {
        return anchor.t();
    }

    @Override
    public Segment segment(long t) {
        return new Segment(anchor.t(), Long.MAX_VALUE, body, mu, MODEL, true, Segment.Cause.ANCHOR);
    }

    @Override
    public TrajectoryResult at(long t) {
        StateVector s = path.at(t - anchor.t());
        return s == null ? new TrajectoryResult.Failure("too close")
                : new TrajectoryResult.Success(new AstroState(body, t, s), OptionalDouble.empty(), good);
    }

    @Override
    public Optional<Bound> bound(long from, long to) {
        StateVector a = path.at(from - anchor.t());
        StateVector b = path.at(to - anchor.t());
        if (a == null || b == null) {
            return Optional.empty();
        }
        double ra = a.position().norm();
        double rb = b.position().norm();
        double min = path.passesPeriapsis(from - anchor.t(), to - anchor.t()) ? path.periapsis() : Math.min(ra, rb);
        double max = path.elliptic() ? path.apoapsis() : Math.max(ra, rb);
        return Optional.of(new Bound(min * (1 - 1e-9), max * (1 + 1e-9), 0.0, Jitter.error(max * (1 + 1e-9))));
    }
}
