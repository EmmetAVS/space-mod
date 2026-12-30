package world01;

/** What the client does about the time in which it cannot draw the new world (spec R4). */
public enum Way {
    /** Minecraft's own loading screen. */
    VANILLA,
    /** No loading screen. */
    CLEAR,
    /** The last picture of the old world stays until the new one can be shown. */
    HOLD
}
