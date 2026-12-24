package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;

/**
 * CORE-13 R3: about a catalog body, an ellipse of eccentricity at most 0.59 whose span starts and
 * ends at least half a radius from the centre gives the bits the propagator gave before CORE-13,
 * so do the Earth's and the Moon's states at every instant, and every span that failed still fails
 * for the same reason. The fingerprints come from the engine at {@code f8611f6} and must not be
 * regenerated from a later one.
 */
class UnchangedSpansTest {
    private static final String ELLIPSES =
            "8a8e83d455216c7d8e2a1e16e0bbab71d853136efe6a9067942e97e400904355";
    private static final String BODY_STATES =
            "4a63e2c19d99d4e99b90eef86299586075c302f3894312c20b744091ef637acb";
    private static final String FAILURES =
            "e80feccde992f67d553addea5fb30f5f6ec86b8acfa815674213dfe9998a6a8c";

    private static final double DAY = 86_400;
    /** The largest eccentricity whose bits R3 keeps. */
    private static final double BOUND = 0.59;

    private static final double[][] BODIES = {
        {3.98600435507e14, 6_371_008.8}, {4.902800118e12, 1_737_400}, {1.3271244e20, 695_700_000}};

    @Test
    void ellipsesUpToTheBoundAreUnchanged() throws NoSuchAlgorithmException {
        KeplerPropagator propagator = new KeplerPropagator();
        MessageDigest ellipses = MessageDigest.getInstance("SHA-256");
        Random random = new Random(59);
        int kept = 0;
        int atTheBound = 0;
        int fromApoapsisToPeriapsis = 0;
        for (int i = 0; i < 60_000; i++) {
            double[] body = BODIES[i % 3];
            double e = switch (i % 4) {
                case 0 -> BOUND * random.nextDouble();
                case 1 -> BOUND - logUniform(random, 1e-12, 0.1);
                case 2 -> BOUND;
                default -> logUniform(random, 1e-9, BOUND);
            };
            double periapsis = body[1] * logUniform(random, 0.5, 100);
            double a = periapsis / (1 - e);
            double period = 2 * Math.PI * Math.sqrt(a * a * a / body[0]);
            // Every third span starts at or near apoapsis and ends near a periapsis passage.
            boolean arriving = i % 3 == i / 3 % 3 && period / 2 <= 29 * DAY;
            double anomaly;
            double duration;
            if (arriving) {
                double off = random.nextInt(3) == 0 ? 0 : logUniform(random, 1e-9, 0.3);
                anomaly = (random.nextBoolean() ? 1 : -1) * (Math.PI - off);
                duration = period / 2 + (random.nextBoolean() ? 1 : -1)
                        * logUniform(random, 1e-6, period / 10);
            } else {
                anomaly = (2 * random.nextDouble() - 1) * Math.PI;
                duration = logUniform(random, 1e-3, 30 * DAY);
            }
            if (random.nextInt(4) == 0) {
                duration = -duration;
            }
            StateVector start = conic(body[0], periapsis, e, anomaly, random);
            PropagationResult result = propagator.propagate(start, body[0], duration);
            if (!(result instanceof PropagationResult.Success success)
                    || Math.min(start.position().norm(), success.state().position().norm())
                            < body[1] / 2) {
                continue;
            }
            kept++;
            if (e > BOUND - 1e-3) {
                atTheBound++;
            }
            if (arriving) {
                fromApoapsisToPeriapsis++;
            }
            ellipses.update((i + " " + success + "\n").getBytes(StandardCharsets.UTF_8));
        }
        String sampled = kept + " kept, " + atTheBound + " at the bound, "
                + fromApoapsisToPeriapsis + " from apoapsis to periapsis";
        assertTrue(kept > 40_000 && atTheBound > 10_000 && fromApoapsisToPeriapsis > 5000, sampled);
        assertEquals(ELLIPSES, HexFormat.of().formatHex(ellipses.digest()), sampled);
    }

    /** At instants over the whole clock, within 30 days of the epoch and a minute apart. */
    @Test
    void earthAndMoonStatesAreUnchanged() throws NoSuchAlgorithmException {
        BodyCatalog catalog = new BodyCatalog();
        MessageDigest states = MessageDigest.getInstance("SHA-256");
        Random random = new Random(1359);
        long month = 30 * 86_400_000_000L;
        for (String id : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON}) {
            for (int i = 0; i < 100_000; i++) {
                long t = switch (i % 4) {
                    case 0 -> random.nextLong();
                    case 1 -> random.nextLong(-month, month);
                    case 2 -> (long) (i / 4 - 12_500) * 60_000_000L;
                    default -> (random.nextBoolean() ? 1 : -1)
                            * (long) logUniform(random, 1, 9.2e18);
                };
                states.update((catalog.state(id, t) + "\n").getBytes(StandardCharsets.UTF_8));
            }
        }
        assertEquals(BODY_STATES, HexFormat.of().formatHex(states.digest()));
    }

    @Test
    void failuresKeepTheirReasons() throws NoSuchAlgorithmException {
        KeplerPropagator propagator = new KeplerPropagator();
        MessageDigest failures = MessageDigest.getInstance("SHA-256");
        Random random = new Random(13);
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
            if (propagator.propagate(start, body[0], duration)
                    instanceof PropagationResult.Failure failure) {
                failed++;
                failures.update((i + " " + failure.reason() + "\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
        }
        assertTrue(failed > 500, failed + " failed");
        assertEquals(FAILURES, HexFormat.of().formatHex(failures.digest()), failed + " failed");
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
