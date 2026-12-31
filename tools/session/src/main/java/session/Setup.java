package session;

/** What must be there before a step begins. */
@FunctionalInterface
public interface Setup {
    /**
     * Called every tick from t = 0 until it returns true. Time runs meanwhile, unless it calls
     * {@link Stage#freeze}; from then on it stands still until the step begins.
     */
    boolean ready(Stage s, int t);

    /** Ticks after which the step is given up. */
    default int limit() {
        return 1200;
    }
}
