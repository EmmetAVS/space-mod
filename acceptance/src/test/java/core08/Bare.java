package core08;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import spacemod.trajectory.Bound;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * A target that offers only {@code segment} and {@code at}. It may start later than the trajectory behind it,
 * lose its state at some instant, or pass to another body there. It counts what else is asked of it. With these two
 * alone, only a refused call shows that it has not started, so such calls are fine.
 */
final class Bare implements Trajectory {
    enum End { NONE, FAILS, OTHER_BODY }

    private final Trajectory behind;
    private final long start;
    private final long until;
    private final End end;
    final AtomicLong bounds = new AtomicLong();

    Bare(Trajectory behind) {
        this(behind, behind.start(), Long.MAX_VALUE, End.NONE);
    }

    Bare(Trajectory behind, long start, long until, End end) {
        this.behind = behind;
        this.start = start;
        this.until = until;
        this.end = end;
    }

    @Override
    public long start() {
        return start;
    }

    private void check(long t) {
        if (t < start) {
            throw new IllegalArgumentException("t = " + t + " is before the start " + start);
        }
    }

    @Override
    public Segment segment(long t) {
        check(t);
        Segment s = behind.segment(Math.max(t, behind.start()));
        boolean first = end != End.OTHER_BODY || t < until;
        String body = first ? s.body() : s.body().equals(T.MOON) ? T.EARTH : T.MOON;
        return new Segment(first ? start : until, end == End.OTHER_BODY && first ? until : Long.MAX_VALUE, body,
            T.mu(body), "suite:bare", false, first ? Segment.Cause.ANCHOR : Segment.Cause.MODEL_CHANGE);
    }

    @Override
    public TrajectoryResult at(long t) {
        check(t);
        if (t >= until && end == End.FAILS) {
            return new TrajectoryResult.Failure("lost");
        }
        TrajectoryResult r = behind.at(t);
        if (t < until || end != End.OTHER_BODY || !(r instanceof TrajectoryResult.Success s)) {
            return r;
        }
        return new TrajectoryResult.Success(T.astro(segment(t).body(), t, s.state().state()), s.propellant(),
            s.accuracyGuaranteed());
    }

    @Override
    public Optional<Bound> bound(long from, long to) {
        bounds.incrementAndGet();
        return Optional.empty();
    }
}
