package spacemod.orbit;

/** Per committed fixture: worst error/limit, how many results the change alters, and (envelope) cost. */
public final class Fixtures {
    static void old(boolean on, double leg, double phase) {
        KeplerPropagator.LEG_LOSS = on ? 0 : leg;
        KeplerPropagator.LATE_LOSS = on ? 0 : 8;
        KeplerPropagator.PHASE_LOSS = on ? Double.POSITIVE_INFINITY : phase;
    }

    public static void main(String[] a) {
        double leg = KeplerPropagator.LEG_LOSS;
        double phase = KeplerPropagator.PHASE_LOSS;
        KeplerPropagator k = new KeplerPropagator();
        for (String file : new String[] {"envelope.csv", "near_radial_flyby.csv", "near_radial.csv", "spec_cases.csv",
                "near_one.csv", "near_parabolic_long.csv", "long.csv"}) {
            var cases = ReferenceFixtures.load(file);
            int changed = 0;
            int over = 0;
            double[] worst = new double[2];
            for (ReferenceFixtures.Case c : cases) {
                PropagationResult[] r = new PropagationResult[2];
                for (int i = 0; i < 2; i++) {
                    old(i == 0, leg, phase);
                    r[i] = k.propagate(c.initial(), c.mu(), c.dt());
                    if (r[i] instanceof PropagationResult.Success s && !Double.isNaN(c.expected().position().x())
                            && s.diagnostics().accuracyGuaranteed()) {
                        AccuracyLimits l = c.limits();
                        AccuracyLimits.Errors e = AccuracyLimits.errors(c.initial(), s.state(), c.expected(), c.mu());
                        double q = Math.max(e.position() / l.position(), e.velocity() / l.velocity());
                        worst[i] = Math.max(worst[i], q);
                        over += i == 1 && l.violation(e) != null ? 1 : 0;
                    }
                }
                changed += r[0].equals(r[1]) ? 0 : 1;
            }
            double[] ns = new double[2];
            for (int round = 0; round < (file.equals("envelope.csv") ? 60 : 0); round++) {
                for (int i = 0; i < 2; i++) {
                    old(i == 0, leg, phase);
                    long t = System.nanoTime();
                    int n = 0;
                    for (int j = 0; j < 40_000 / cases.size() + 1; j++) {
                        for (ReferenceFixtures.Case c : cases) {
                            n += k.propagate(c.initial(), c.mu(), c.dt()) instanceof PropagationResult.Success ? 1 : 1;
                        }
                    }
                    double q = (System.nanoTime() - t) / (double) n;
                    ns[i] = round < 20 ? 0 : ns[i] == 0 ? q : Math.min(ns[i], q);
                }
            }
            System.out.printf("%-26s %5d cases, %4d changed, over limit %d, worst error/limit %.3f -> %.3f, %.0f -> %.0f ns%n",
                    file, cases.size(), changed, over, worst[0], worst[1], ns[0], ns[1]);
        }
    }
}
