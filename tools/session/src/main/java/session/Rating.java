package session;

/** What a step asks when it is over. */
public record Rating(String question, int seconds) {
    /** 1 to 5, and on after 8 s without an answer. */
    public static final Rating OPTIONAL = new Rating("Rate this step: 1 (broken) to 5 (perfect).", 8);
    public static final Rating NONE = new Rating("", 0);
}
