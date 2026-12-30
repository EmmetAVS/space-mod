package world01.math;

/**
 * The way {@code hold}, without Minecraft: from the server's notice on every finished frame is kept; from the
 * crossing's first message the last one is shown in place of what is drawn, until the new world can be; then it is
 * faded out. Times are in nanoseconds.
 */
public final class Hold {
    public static final long FADE = 200_000_000L;
    /** How long to wait at most for the new world before showing what there is. */
    public static final long GIVE_UP = 2_000_000_000L;

    /** @param keep whether to keep this finished frame; @param opacity of the kept one over it, 0 for not at all */
    public record Frame(boolean keep, float opacity) {}

    private enum Phase { IDLE, KEEPING, HOLDING, FADING }

    private static final Frame NOTHING = new Frame(false, 0);
    private Phase phase = Phase.IDLE;
    private boolean kept;
    private long since;
    private boolean gaveUp;

    public void soon() {
        if (phase == Phase.IDLE || phase == Phase.FADING) {
            phase = Phase.KEEPING;
            kept = false;
        }
    }

    /** The crossing was announced and is not coming. */
    public void off() {
        if (phase == Phase.KEEPING) {
            phase = Phase.IDLE;
        }
    }

    public void begin(long now) {
        if (phase == Phase.KEEPING && kept) {
            phase = Phase.HOLDING;
            since = now;
            gaveUp = false;
        } else {
            phase = Phase.IDLE; // Nothing to show: nobody was told in time.
        }
    }

    /** The player is not in the craft that crossed after all. */
    public void cancel(long now) {
        if (phase == Phase.HOLDING) {
            phase = Phase.FADING;
            since = now;
        }
    }

    public boolean holding() {
        return phase == Phase.HOLDING;
    }

    public boolean gaveUp() {
        return gaveUp;
    }

    /** Called with each finished frame. @param ready whether that frame showed the new world as it should be */
    public Frame frame(long now, boolean ready) {
        switch (phase) {
            case KEEPING -> {
                kept = true;
                return new Frame(true, 0);
            }
            case HOLDING -> {
                gaveUp = !ready && now - since >= GIVE_UP;
                if (!ready && !gaveUp) {
                    return new Frame(false, 1);
                }
                phase = Phase.FADING;
                since = now;
                return new Frame(false, 1);
            }
            case FADING -> {
                float left = 1 - (float) (now - since) / FADE;
                if (left <= 0) {
                    phase = Phase.IDLE;
                    return NOTHING;
                }
                return new Frame(false, left);
            }
            default -> {
                return NOTHING;
            }
        }
    }
}
