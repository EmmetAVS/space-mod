package session;

/** Writes rows of one channel; the time, step and attempt are put in front by the tool. */
@FunctionalInterface
public interface Row {
    /** One row, with a value for each column. Numbers are written with at most six decimals, null as nothing. */
    void write(Object... values);
}
