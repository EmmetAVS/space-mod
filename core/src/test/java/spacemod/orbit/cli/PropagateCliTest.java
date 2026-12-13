package spacemod.orbit.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PropagateCliTest {

    private record Run(int code, String out, String err) {
    }

    private static Run run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = PropagateCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Run(code, out.toString(StandardCharsets.UTF_8),
                err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void fullCircularOrbitPrintsSuccessJson() {
        Run r = run("--mu", "3.986004418e14", "--r", "7000000,0,0", "--v",
                "0,7546.053290107542,0", "--dt", "5828.516637686015");
        assertEquals(0, r.code());
        assertEquals(1, r.out().lines().count());
        assertTrue(r.out().startsWith("{\"status\":\"SUCCESS\",\"failureReason\":null"), r.out());
        assertTrue(r.out().contains("\"conic\":\"ELLIPTIC\""), r.out());
        assertTrue(r.out().contains("\"algorithm\":\"universal-variable-kepler/laguerre-conway\""));
        String pos = r.out().replaceAll(".*\"position\":\\[([^\\]]*)\\].*\\s*", "$1");
        String[] p = pos.split(",");
        double dx = Double.parseDouble(p[0]) - 7_000_000.0;
        double dy = Double.parseDouble(p[1]);
        assertTrue(Math.hypot(dx, dy) < 0.01, pos);
    }

    @Test
    void invalidMuPrintsFailureJsonAndExitsTwo() {
        Run r = run("--mu", "0", "--r", "1,0,0", "--v", "0,1,0", "--dt", "1");
        assertEquals(2, r.code());
        assertTrue(r.out().startsWith("{\"status\":\"FAILURE\",\"failureReason\":\"INVALID_INPUT\","
                + "\"message\":\"mu must be > 0\""), r.out());
        assertTrue(r.out().contains("\"position\":null"));
        assertTrue(r.out().contains("\"energyDrift\":null"));
    }

    @Test
    void badArgumentsExitSixtyFour() {
        Run r = run("--mu", "1", "--r", "1,0");
        assertEquals(64, r.code());
        assertTrue(r.err().contains("usage:"), r.err());
        assertEquals("", r.out());
        assertEquals(64, run("--bogus", "1").code());
        assertEquals(64, run("--mu", "abc", "--r", "1,0,0", "--v", "0,1,0", "--dt", "1").code());
    }
}
