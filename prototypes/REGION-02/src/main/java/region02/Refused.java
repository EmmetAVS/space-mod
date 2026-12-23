package region02;

/** A request the prototype will not carry out, with why. */
public final class Refused extends RuntimeException {
    public Refused(String message) {
        super(message);
    }
}
