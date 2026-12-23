package spacemod.orbit;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * The remaining fixed numbers: the Stumpff series switch at |z| = 1, and how large a corruption of
 * the returned position the success checks notice. Needs run.sh.
 */
public final class Margins {
    static final MathContext MC = new MathContext(50);

    /** c_k(z) = sum (-z)^j / (2j+k)!, summed far past convergence. */
    static double exact(int k, double z) {
        BigDecimal term = BigDecimal.ONE;
        for (int i = 2; i <= k; i++) {
            term = term.divide(BigDecimal.valueOf(i), MC);
        }
        BigDecimal sum = term;
        BigDecimal negZ = new BigDecimal(z).negate();
        for (int j = 1; j < 60; j++) {
            term = term.multiply(negZ, MC).divide(BigDecimal.valueOf((long) (2 * j + k - 1) * (2 * j + k)), MC);
            sum = sum.add(term, MC);
        }
        return sum.doubleValue();
    }

    public static void main(String[] args) {
        // Largest error in ulps either side of the switch. The closed form is reached below |z| = 1
        // only in this probe, by calling it through a scaled limit.
        for (double[] band : new double[][] {{0.25, 0.5}, {0.5, 1}, {1, 2}, {2, 4}}) {
            double[] worst = new double[4];
            for (int i = 0; i <= 2000; i++) {
                double a = band[0] + (band[1] - band[0]) * i / 2000.0;
                for (double z : new double[] {a, -a}) {
                    StumpffFunctions c = new StumpffFunctions();
                    c.evaluate(z);
                    double[] got = {c.c0, c.c1, c.c2, c.c3};
                    for (int k = 0; k < 4; k++) {
                        double e = exact(k, z);
                        worst[k] = Math.max(worst[k], Math.abs(got[k] - e) / Math.ulp(e));
                    }
                }
            }
            System.out.printf("Stumpff, |z| in [%s, %s]: worst error c0 %.1f, c1 %.1f, c2 %.1f, c3 %.1f ulp%n",
                    band[0], band[1], worst[0], worst[1], worst[2], worst[3]);
        }
        // Smallest relative radial corruption of the position that the checks reject.
        double mu = 3.986004418e14;
        double r0 = 6.771e6;
        StateVector leo = new StateVector(new Vector3(r0, 0, 0), new Vector3(0, Math.sqrt(mu / r0), 0));
        StateVector ellipse = new StateVector(new Vector3(r0, 0, 0), new Vector3(0, 1.3 * Math.sqrt(mu / r0), 0));
        StateVector escape = new StateVector(new Vector3(r0, 0, 0), new Vector3(0, 2 * Math.sqrt(mu / r0), 0));
        KeplerPropagator k = new KeplerPropagator();
        for (Object[] c : new Object[][] {{"circular LEO", leo}, {"ellipse", ellipse}, {"hyperbola", escape}}) {
            for (double dt : new double[] {60, 3600, 30 * 86400}) {
                double detected = Double.NaN;
                String check = "";
                for (double f = 1e-16; f < 1; f *= 1.2) {
                    KeplerPropagator.faultInjection = f;
                    PropagationResult r = k.propagate((StateVector) c[1], mu, dt);
                    if (r instanceof PropagationResult.Failure failure) {
                        detected = f;
                        check = failure.message();
                        break;
                    }
                }
                KeplerPropagator.faultInjection = 0;
                PropagationResult.Success ok = (PropagationResult.Success) k.propagate((StateVector) c[1], mu, dt);
                System.out.printf("%s, %.0f s: smallest rejected relative radial error %.1e (%.2g m): %s%n",
                        c[0], dt, detected, detected * ok.state().position().norm(), check);
            }
        }
    }
}
