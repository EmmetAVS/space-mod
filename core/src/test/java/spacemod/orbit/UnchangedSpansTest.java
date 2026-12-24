package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * CORE-13 R3: about a catalog body, an ellipse whose span starts and ends at least half a radius
 * from the centre gives the bits the propagator gave before CORE-13, and every span that failed
 * still fails for the same reason. The fingerprints come from the engine at {@code f8611f6} and
 * must not be regenerated from a later one.
 */
class UnchangedSpansTest {
    private static final String ELLIPSES =
            "0b19b315fe27a793f0b04be46959296054e14804da16c52118290604e3a95e3d";
    private static final String FAILURES =
            "e80feccde992f67d553addea5fb30f5f6ec86b8acfa815674213dfe9998a6a8c";

    private static final double DAY = 86_400;

    private static final double[][] BODIES = {
        {3.98600435507e14, 6_371_008.8}, {4.902800118e12, 1_737_400}, {1.3271244e20, 695_700_000}};

    @Test
    void ellipsesAndFailuresAreUnchanged() throws NoSuchAlgorithmException {
        KeplerPropagator propagator = new KeplerPropagator();
        MessageDigest ellipses = MessageDigest.getInstance("SHA-256");
        MessageDigest failures = MessageDigest.getInstance("SHA-256");
        Random random = new Random(13);
        int kept = 0;
        int nearTheLimit = 0;
        int inboundForDays = 0;
        int failed = 0;
        for (int i = 0; i < 60_000; i++) {
            double[] body = BODIES[i % 3];
            boolean days = i % 4 == 3;
            boolean plunge = i % 8 == 0;
            double e = switch (i % 4) {
                case 0 -> 0.9 * random.nextDouble();
                case 1 -> 0.9 + 0.0999 * random.nextDouble();
                case 2 -> 1 - logUniform(random, 1e-14, 1e-2);
                default -> 1 - logUniform(random, 1e-9, 0.7);
            };
            if (plunge) {
                e = 1 + (random.nextBoolean() ? 1 : -1) * logUniform(random, 1e-10, 1e-2);
            }
            double periapsis = body[1] * (plunge ? logUniform(random, 1e-7, 1e-4)
                    : logUniform(random, 0.01, 100));
            double limit = e < 1 ? Math.PI : 0.95 * StrictMath.acos(-1 / e);
            double anomaly = plunge
                    ? -StrictMath.acos((periapsis * (1 + e)
                            / (body[1] * logUniform(random, 0.5, e < 1 ? 1 : 100)) - 1) / e)
                    : (2 * random.nextDouble() - 1) * limit;
            double duration = days ? logUniform(random, DAY, 30 * DAY)
                    : logUniform(random, 1e-3, 30 * DAY);
            if (random.nextInt(4) == 0) {
                duration = -duration;
            }
            if (days) {
                anomaly = -Math.signum(duration) * Math.abs(anomaly);
            }
            if (Double.isNaN(anomaly)) {
                continue;
            }
            StateVector start = conic(body[0], periapsis, e, anomaly, random);
            PropagationResult result = propagator.propagate(start, body[0], duration);
            if (result instanceof PropagationResult.Failure failure) {
                failed++;
                failures.update((i + " " + failure.reason() + "\n")
                        .getBytes(StandardCharsets.UTF_8));
                continue;
            }
            PropagationResult.Success success = (PropagationResult.Success) result;
            double from = start.position().norm() / body[1];
            double to = success.state().position().norm() / body[1];
            if (success.diagnostics().conic() == Conic.ELLIPTIC && Math.min(from, to) >= 0.5) {
                kept++;
                if (Math.min(from, to) < 1) {
                    nearTheLimit++;
                }
                if (days) {
                    inboundForDays++;
                }
                ellipses.update((i + " " + success + "\n").getBytes(StandardCharsets.UTF_8));
            }
        }
        String sampled = kept + " kept, " + nearTheLimit + " near the limit, " + inboundForDays
                + " inbound for days, " + failed + " failed";
        assertTrue(kept > 30_000 && nearTheLimit > 1000 && inboundForDays > 5000 && failed > 500,
                sampled);
        assertEquals(ELLIPSES, HexFormat.of().formatHex(ellipses.digest()), sampled);
        assertEquals(FAILURES, HexFormat.of().formatHex(failures.digest()), sampled);
    }

    private static double logUniform(Random random, double low, double high) {
        return low * StrictMath.pow(high / low, random.nextDouble());
    }

    /** The state at true anomaly {@code nu} of a conic in a randomly oriented plane. */
    private static StateVector conic(double mu, double periapsis, double e, double nu,
            Random random) {
        Vector3 x = unit(random);
        Vector3 other = unit(random);
        Vector3 y = other.minus(x.scale(x.dot(other)));
        y = y.scale(1 / y.norm());
        double semiLatus = periapsis * (1 + e);
        double r = semiLatus / (1 + e * StrictMath.cos(nu));
        double speed = Math.sqrt(mu / semiLatus);
        return new StateVector(
                x.scale(r * StrictMath.cos(nu)).plus(y.scale(r * StrictMath.sin(nu))),
                x.scale(-speed * StrictMath.sin(nu))
                        .plus(y.scale(speed * (e + StrictMath.cos(nu)))));
    }

    private static Vector3 unit(Random random) {
        Vector3 v = new Vector3(random.nextGaussian(), random.nextGaussian(),
                random.nextGaussian());
        return v.scale(1 / v.norm());
    }
}
