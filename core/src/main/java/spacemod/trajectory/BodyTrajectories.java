package spacemod.trajectory;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.bodies.OrbitalElements;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Trajectories of the catalog's bodies (CORE-07 R3.3). Static methods only. */
public final class BodyTrajectories {
    public static final String RAILS_MODEL = "spacemod:body-rails";
    public static final String CENTRE_MODEL = "spacemod:body-centre";

    private static final double WIDEN = 1e-9;

    private BodyTrajectories() {}

    /**
     * A body's motion about its parent, from {@link BodyCatalog#state}: one segment from
     * {@link BodyCatalog#EPOCH_UT}, warp eligible, accuracy always guaranteed (CORE-04 §6: bodies
     * are where the catalog puts them).
     *
     * @throws IllegalArgumentException for the root body or an unknown body
     */
    public static Trajectory of(BodyCatalog catalog, String body) {
        Objects.requireNonNull(catalog, "catalog");
        Body b = catalog.body(Objects.requireNonNull(body, "body"));
        if (b.parentId() == null) {
            throw new IllegalArgumentException(body + " has no parent and so no motion about one");
        }
        return new Rails(catalog, b, catalog.body(b.parentId()).mu());
    }

    /**
     * A body's centre as a subject: the zero state about the body itself at every instant from
     * {@link BodyCatalog#EPOCH_UT}. It is how a body takes part in a search.
     *
     * @throws IllegalArgumentException for an unknown body
     */
    public static Trajectory centreOf(BodyCatalog catalog, String body) {
        Objects.requireNonNull(catalog, "catalog");
        catalog.body(Objects.requireNonNull(body, "body"));
        return new Centre(body);
    }

    private record Rails(BodyCatalog catalog, Body body, double parentMu) implements Trajectory {
        @Override
        public long start() {
            return BodyCatalog.EPOCH_UT;
        }

        @Override
        public Segment segment(long t) {
            requireStarted(t);
            return new Segment(BodyCatalog.EPOCH_UT, Long.MAX_VALUE, body.parentId(), parentMu,
                    RAILS_MODEL, true, Segment.Cause.ANCHOR);
        }

        @Override
        public TrajectoryResult at(long t) {
            requireStarted(t);
            StateVector state;
            try {
                state = catalog.state(body.id(), t);
            } catch (IllegalStateException | ArithmeticException failure) {
                return new TrajectoryResult.Failure(
                        "cannot propagate " + body.id() + ": " + failure.getMessage());
            }
            return new TrajectoryResult.Success(new AstroState(body.parentId(), t, state),
                    OptionalDouble.empty(), true);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            requireStarted(from);
            if (from > to) {
                throw new IllegalArgumentException("from " + from + " is after to " + to);
            }
            OrbitalElements o = body.orbit();
            double a = o.semiMajorAxis();
            double e = o.eccentricity();
            double min = a * (1 - e) * (1 - WIDEN);
            double max = a * (1 + e) * (1 + WIDEN);
            double fastest = Math.sqrt(parentMu * (2 / min - 1 / a));
            double seconds = Math.max(to, 0) / 1e6;
            double error = Jitter.error(e, fastest, seconds, parentMu / (min * min), max);
            return Optional.of(new Bound(min, max, 0.0, error));
        }
    }

    private record Centre(String body) implements Trajectory {
        @Override
        public long start() {
            return BodyCatalog.EPOCH_UT;
        }

        @Override
        public Segment segment(long t) {
            requireStarted(t);
            return new Segment(BodyCatalog.EPOCH_UT, Long.MAX_VALUE, body, 0.0, CENTRE_MODEL,
                    true, Segment.Cause.ANCHOR);
        }

        @Override
        public TrajectoryResult at(long t) {
            requireStarted(t);
            return new TrajectoryResult.Success(
                    new AstroState(body, t, new StateVector(Vector3.ZERO, Vector3.ZERO)),
                    OptionalDouble.empty(), true);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            requireStarted(from);
            if (from > to) {
                throw new IllegalArgumentException("from " + from + " is after to " + to);
            }
            return Optional.of(new Bound(0.0, 0.0, 0.0, 0.0));
        }
    }

    private static void requireStarted(long t) {
        if (t < BodyCatalog.EPOCH_UT) {
            throw new IllegalArgumentException(
                    "t = " + t + " is before the start " + BodyCatalog.EPOCH_UT);
        }
    }
}
