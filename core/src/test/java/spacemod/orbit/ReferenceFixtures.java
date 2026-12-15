package spacemod.orbit;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads the reference fixtures written by {@code tools/reference/generate_reference.py}.
 *
 * <p>Columns: id, mu, rx, ry, rz, vx, vy, vz, dt, ex_rx, ex_ry, ex_rz, ex_vx, ex_vy, ex_vz, conic,
 * period_or_nan, kappa_pos, kappa_vel, note, then optional extra columns. kappa is the conditioning
 * of the case (ExecPlan 001, D16): the largest change in the exact answer when one input moves by
 * one ulp. Numbers have 17 significant digits and parse
 * back to exactly the doubles the generator used.
 */
final class ReferenceFixtures {

    record Case(String id, double mu, StateVector initial, double dt, StateVector expected,
            String conic, double period, double kappaPos, double kappaVel, String note,
            List<String> extra) {
        AccuracyLimits limits() {
            return AccuracyLimits.of(initial, expected, mu, dt, period, kappaPos, kappaVel);
        }

        @Override
        public String toString() {
            return id;
        }
    }

    private ReferenceFixtures() {
    }

    static List<Case> load(String name) {
        String path = "/reference/" + name;
        try (InputStream in = ReferenceFixtures.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + path);
            }
            BufferedReader reader =
                    new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            reader.readLine(); // header
            List<Case> cases = new ArrayList<>();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank()) {
                    continue;
                }
                String[] c = line.split(",", -1);
                cases.add(new Case(c[0], d(c[1]),
                        new StateVector(new Vector3(d(c[2]), d(c[3]), d(c[4])),
                                new Vector3(d(c[5]), d(c[6]), d(c[7]))),
                        d(c[8]),
                        new StateVector(new Vector3(d(c[9]), d(c[10]), d(c[11])),
                                new Vector3(d(c[12]), d(c[13]), d(c[14]))),
                        c[15], d(c[16]), d(c[17]), d(c[18]), c[19],
                        List.of(c).subList(20, c.length)));
            }
            return List.copyOf(cases);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static double d(String s) {
        return Double.parseDouble(s);
    }
}
