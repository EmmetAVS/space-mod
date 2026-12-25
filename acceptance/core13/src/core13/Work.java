package core13;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Report files. */
final class Work {
    private Work() {}

    /** Sample sizes are multiplied by this. */
    static final double EFFORT = Double.parseDouble(System.getProperty("core13.effort", "1"));

    static int count(int n) {
        return (int) Math.max(1, n * EFFORT);
    }

    static void report(String file, String text) {
        System.out.println(text);
        try {
            Path dir = Path.of(System.getProperty("core13.reportDir"));
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(file), text + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
