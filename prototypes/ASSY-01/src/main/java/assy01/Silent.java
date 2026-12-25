package assy01;

/** What the mixins hold back while {@link Mover} changes blocks. Server thread only. */
public final class Silent {
    /** A block change runs neither the old block's onRemove nor the new one's onPlace. */
    public static boolean on;
    /** A block change does not make an empty block entity: the saved one is added just after. */
    public static boolean noDefaultEntity;
    /** Counts the chunk and entity writes the game reported as failed. */
    public static volatile int writeFailures;

    private Silent() {}
}
