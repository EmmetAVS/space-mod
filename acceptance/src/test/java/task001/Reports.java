package task001;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Writes human-readable measurement reports to build/reports/acceptance. */
public final class Reports {
    private Reports() {}

    public static Path dir() {
        String d = System.getProperty("acceptance.reportDir", "build/reports/acceptance");
        return Path.of(d);
    }

    public static synchronized void write(String name, List<String> lines) {
        try {
            Files.createDirectories(dir());
            Files.write(dir().resolve(name), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
