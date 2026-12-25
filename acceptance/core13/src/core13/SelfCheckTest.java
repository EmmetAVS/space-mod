package core13;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import task001.Accuracy;

/** The double-double tools against the 110-digit cases. */
class SelfCheckTest {
    private static double[] six(Cases.Case c) {
        return new double[] {c.r0()[0], c.r0()[1], c.r0()[2], c.v0()[0], c.v0()[1], c.v0()[2]};
    }

    private static double distance(DD[] got, BigDecimal[] want) {
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double d = new BigDecimal(got[i].hi()).add(new BigDecimal(got[i].lo())).subtract(want[i]).doubleValue();
            sum += d * d;
        }
        return Math.sqrt(sum);
    }

    private static double size(BigDecimal[] a) {
        return Accuracy.norm(Accuracy.toDoubles(a)).doubleValue();
    }

    /** The reference's own error is negligible against every limit. */
    @Test
    void referenceStates() {
        var cases = new ArrayList<>(Cases.load("accuracy.csv"));
        Cases.load("rule.csv").stream().filter(c -> c.supported() && !c.fails()).forEach(cases::add);
        double worst = 0;
        String where = "";
        for (Cases.Case c : cases) {
            Ref.State ref = Ref.propagate(six(c), c.mu(), c.dt());
            double factor = c.periods() >= 0 ? Math.min(Math.max(c.periods(), 1), 100) : 1;
            double pos = distance(ref.r(), c.r()) / (0.01 * factor + 1e-14 * size(c.r()) + 8 * c.kappaR());
            double vel = distance(ref.v(), c.v()) / (1e-5 * factor + 1e-14 * size(c.v()) + 8 * c.kappaV());
            if (!(Math.max(pos, vel) <= worst)) {
                worst = Math.max(pos, vel);
                where = c.describe();
            }
        }
        System.out.println("reference error / limit: " + worst + " at " + where);
        assertTrue(cases.size() > 6000 && worst < 1e-6, worst + " at " + where);
    }

    /** The rule's double-double margin has the sign, and about the size, of the 110-digit one. */
    @Test
    void ruleMargins() {
        var bad = new Cases.Failures();
        int checked = 0;
        for (Cases.Case c : Cases.load("rule.csv")) {
            double noise = Rule.noise(six(c), c.mu(), c.dt(), c.fraction());
            if (Math.abs(c.margin()) < 10 * noise) {
                continue;
            }
            double margin = Rule.margin(six(c), c.mu(), c.dt(), c.fraction());
            checked++;
            if (margin < 0 != c.fails() || Math.abs(margin - c.margin()) > noise + 1e-12 * Math.abs(c.margin())) {
                bad.add(margin + " " + c.describe());
            }
        }
        assertTrue(checked > 6000, "suite defect: " + checked);
        bad.check("rule margins");
    }

    /** The limits, against the values the spec states for main (R2, last row). */
    @Test
    void specRatiosOnTheEarlierPropagator() {
        double[] want = {3.54, 2.05, 4.28, 3.35};
        var spec = Cases.load("accuracy.csv").stream().filter(c -> c.group().equals("spec")).toList();
        for (int i = 0; i < 4; i++) {
            var c = spec.get(i);
            var out = Engine.EARLIER.run(six(c), c.mu(), c.dt());
            assertEquals(want[i], Limits.worst(six(c), c.mu(), c.dt(), out.state(), 0), 0.006, c.id());
        }
    }

    /** S1 as measured here, against the values CR-2 states for the earlier propagator. */
    @Test
    void secondDifferencesOnTheEarlierPropagator() {
        double[] want = {20_751, 10_324};
        for (int i = 0; i < 2; i++) {
            var p = SmoothTest.path(SmoothTest.CR2[i], i == 0 ? Orbits.MU[1] : Orbits.MU[0], false, "earlier", null);
            assertEquals(want[i], 2048 * SmoothTest.ratio(p, SmoothTest.CR2_AT[i]), 1, "case " + i);
        }
    }
}
