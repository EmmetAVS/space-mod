package region01;

/** A reason something cannot be done; thrown before anything has been changed. */
public final class Refused extends RuntimeException {
    public Refused(String reason) {
        super(reason, null, false, false);
    }
}
