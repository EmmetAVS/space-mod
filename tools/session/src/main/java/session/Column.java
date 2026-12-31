package session;

/** One column of a channel. The unit is a word for whoever reads the recording: "m", "s", "id". */
public record Column(String name, String unit) {
    /** From {@code "x m"}, or a name alone. */
    static Column of(String text) {
        int space = text.indexOf(' ');
        return space < 0 ? new Column(text, "") : new Column(text.substring(0, space), text.substring(space + 1));
    }
}
