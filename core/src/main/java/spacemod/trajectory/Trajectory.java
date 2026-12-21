package spacemod.trajectory;

import java.util.Optional;

/**
 * An object's motion as a function of universe time from {@link #start()} on (CORE-04 §2): a state
 * at any instant, the segment (one provider, one central body) that instant falls in, and
 * conservative bounds over a closed interval inside one segment.
 *
 * <p>Implementations are safe to use from several threads, and every operation is a pure function
 * of its arguments and the construction arguments (CORE-04 P1): the answer never depends on what
 * was asked before.
 */
public interface Trajectory {

    /** The first instant at which the trajectory is defined, in microseconds. */
    long start();

    /**
     * The segment with {@code start <= t < end}. Segments tile {@code [start(), Long.MAX_VALUE)}.
     * Does not depend on whether {@link #at} fails.
     *
     * @throws IllegalArgumentException if {@code t < start()}
     */
    Segment segment(long t);

    /**
     * The state at {@code t}, or why there is none. Never throws for {@code t >= start()}.
     *
     * @throws IllegalArgumentException if {@code t < start()}
     */
    TrajectoryResult at(long t);

    /**
     * Conservative numbers true of this provider's own output at every integer instant of
     * {@code [from, to]} at which {@link #at} succeeds (CORE-07 R2, properties B1 to B3), or empty
     * when the provider cannot give any ("no bound").
     *
     * @throws IllegalArgumentException unless {@code start() <= from <= to <= segment(from).end()}
     */
    Optional<Bound> bound(long from, long to);
}
