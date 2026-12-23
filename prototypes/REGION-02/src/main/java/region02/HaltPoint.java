package region02;

import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Where a transfer is to be interrupted, and what happens there: {@code <procedure>:<kind>:<step>:<mode>},
 * for example {@code near:split:MOVE:abrupt}. Step {@code NONE} is after the transfer. Used once.
 *
 * @param action what to do at that boundary; given the mode
 */
public record HaltPoint(String procedure, String kind, Transfer.Step step, String mode,
        BiConsumer<HaltPoint, Transfer> action) {
    public static HaltPoint parse(String text, BiConsumer<HaltPoint, Transfer> action) {
        String[] parts = text.split(":");
        if (parts.length != 4) {
            throw new IllegalArgumentException("expected procedure:kind:step:mode, got " + text);
        }
        return new HaltPoint(parts[0], parts[1], Transfer.Step.valueOf(parts[2].toUpperCase(Locale.ROOT)), parts[3],
                action);
    }

    boolean matches(Transfer transfer) {
        return transfer.procedure().equals(procedure) && transfer.kind().equals(kind);
    }
}
