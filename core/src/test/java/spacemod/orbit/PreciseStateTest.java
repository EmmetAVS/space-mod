package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;

/** The planner's precise coast has a state wherever {@code Coast} has one, and the same one. */
class PreciseStateTest {
    private static final double[] MUS = {3.98600435507e14, 4.902800118e12, 1.32712440041279e20};

    private static double logUniform(Random random, double low, double high) {
        return low * Math.exp(random.nextDouble() * Math.log(high / low));
    }

    private static Vector3 direction(Random random) {
        while (true) {
            Vector3 v = new Vector3(2 * random.nextDouble() - 1, 2 * random.nextDouble() - 1,
                    2 * random.nextDouble() - 1);
            if (v.norm() > 0.1 && v.norm() <= 1) {
                return v.scale(1 / v.norm());
            }
        }
    }

    @Test
    void agreesWithCoastForAnyShapeOfPathAndAnyTime() {
        List<String> problems = new CopyOnWriteArrayList<>();
        IntStream.range(0, 40_000).parallel().forEach(i -> {
            Random random = new Random(i * 31L + 7);
            double mu = MUS[i % 3];
            double distance = logUniform(random, 1e3, 1e12);
            int kind = random.nextInt(5);
            // Speeds over the circular one: near escape, very near escape, or anything.
            double speed = kind == 0 ? logUniform(random, 1.3, 1.6)
                    : kind == 1 ? Math.sqrt(2) * (1 + (random.nextBoolean() ? 1 : -1)
                            * logUniform(random, 1e-15, 1e-3))
                    : logUniform(random, 1e-6, 1e4);
            Vector3 position = direction(random).scale(distance);
            Vector3 along = direction(random);
            if (kind == 3) {
                // Nearly straight in or out.
                along = position.scale((random.nextBoolean() ? 1 : -1) / distance)
                        .plus(direction(random).scale(logUniform(random, 1e-9, 1e-1)));
            }
            StateVector state = new StateVector(position,
                    along.scale(speed * Math.sqrt(mu / distance) / along.norm()));
            long micros = (long) logUniform(random, 1, 4e18) * (random.nextInt(4) == 0 ? -1 : 1);
            if (!(Coast.of(new AstroState("", 0, state), mu).at(micros)
                    instanceof CoastResult.Success coast)) {
                return;
            }
            PreciseState precise = PreciseState.of(state).after(mu, micros);
            if (precise == null) {
                problems.add("none: " + mu + " " + state + " " + micros);
                return;
            }
            StateVector other = coast.state().state();
            if (coast.accuracyGuaranteed()
                    && !(precise.positionOff(other.position()).norm()
                                    <= 1e-6 * other.position().norm() + 1e-3
                            && precise.velocityOff(other.velocity()).norm()
                                    <= 1e-6 * other.velocity().norm() + 1e-9)) {
                problems.add("differs: " + mu + " " + state + " " + micros);
            }
        });
        assertTrue(problems.isEmpty(), () -> problems.size() + " problems, first: "
                + problems.subList(0, Math.min(3, problems.size())));
    }
}
