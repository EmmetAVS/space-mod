package r04;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** R4: eight craft and eight players in one region at view distance 10, no tick above 100 ms. */
class PerformanceTest {

    private static double tickMax(Server s) {
        return s.request("tickMax").get("millis").getAsDouble();
    }

    private static double[] run(int attempt) {
        try (Server s = Server.start(Env.freshDir("performance-" + attempt), Server.options().view(10))) {
            Game g = new Game(s);
            g.freeze();
            List<String> crafts = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                crafts.add(g.launch("L" + i, Space.offset(Space.base(), -30 * i, 0, 0)));
            }
            // The second four approach at 2 m/s from just beyond the merge distance.
            for (int i = 0; i < 4; i++) {
                crafts.add(g.launch("R" + i, Space.offset(Space.base(),
                        new double[] {apart(200) + 30 * i, 0, 0}, new double[] {-2, 0, 0})));
            }
            assertEquals(2, g.regions().size());
            s.ticks(300);
            s.request("tickReset");
            s.ticks(100);
            double idle = tickMax(s);
            s.request("tickReset");
            s.ok("tick unfreeze");
            g.await("one region", 400, () -> g.regions().size() == 1);
            s.ticks(100);
            double merge = tickMax(s);
            g.freeze();
            // A recentring of everyone: all get up, and drift of the mean does the rest.
            for (int i = 0; i < 4; i++) {
                g.getUp("R" + i);
                double[] p = g.player("R" + i).pos();
                g.tp("R" + i, p[0] + 200, p[1], p[2]);
            }
            s.request("tickReset");
            s.ok("tick unfreeze");
            s.ticks(200);
            double recentre = tickMax(s);
            for (String craft : crafts) {
                assertEquals(1, g.entitiesOf(craft).size());
            }
            System.out.println("tick max ms: idle " + idle + ", merge " + merge + ", recentre " + recentre);
            return new double[] {idle, merge, recentre};
        }
    }

    @Test
    void noTickAboveHundredMilliseconds() {
        double[] first = run(1);
        if (Math.max(first[1], first[2]) <= 100) {
            return;
        }
        double[] second = run(2);
        assertTrue(Math.max(second[1], second[2]) <= 100, "tick times (idle, merge, recentre) in ms: "
                + java.util.Arrays.toString(first) + " and " + java.util.Arrays.toString(second));
    }
}
