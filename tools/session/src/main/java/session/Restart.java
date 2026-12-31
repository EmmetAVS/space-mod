package session;

/** How a step ends the server. */
public enum Restart {
    /** As the stop command does: everything is saved. */
    STOP,
    /** At once and with nothing saved, as when the machine fails. */
    KILL
}
