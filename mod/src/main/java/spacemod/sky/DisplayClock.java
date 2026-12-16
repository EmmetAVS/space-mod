package spacemod.sky;

/**
 * The universe time the sky is drawn at, on a client (FLY-01 R5). The server sends its clock once a
 * tick, and the values arrive with jitter, so this follows them: once per client tick it picks
 * where the drawn time will be a tick later, and frames interpolate between the two.
 *
 * <p>It aims to stay {@link #LAG_MICROS} behind the newest value, which leaves room for a late
 * packet, and never draws past the newest value, which is what makes it stop when the clock stops.
 * A difference too large to be jitter is a jump and is taken at once.
 */
public final class DisplayClock {
    private static final long TICK_MICROS = 50_000;
    static final long LAG_MICROS = 100_000;
    static final long SNAP_MICROS = 500_000;

    private boolean running;
    private long from;
    private long to;

    public void reset() {
        running = false;
    }

    public boolean isRunning() {
        return running;
    }

    /** Once per client tick, with the newest value received from the server. */
    public void tick(long latest) {
        if (!running || latest < to || latest - to > SNAP_MICROS) {
            running = true;
            from = latest;
            to = latest;
            return;
        }
        from = to;
        long steady = from + TICK_MICROS;
        long next = steady + (latest - LAG_MICROS - steady) / 10;
        to = Math.max(from, Math.min(next, latest));
    }

    /** The time to draw a frame at, {@code partialTick} of the way through the client tick. */
    public long at(float partialTick) {
        return from + (long) ((to - from) * (double) partialTick);
    }
}
