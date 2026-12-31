package spacemod.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.DoubleAccumulator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.TrajectoryResult;

/** R2 to R4 on random single burns over the whole of R4's range. */
class BurnAccuracyTest {
    private static final ManoeuvrePlanner PLANNER = new ManoeuvrePlanner(Fixtures.CATALOG);

    /** A case inside R4's range, or null if the draw fell outside it. */
    record Case(Craft craft, ManoeuvreNode node, StateVector atNode, double seconds,
            double angle) {}

    static Case draw(Random random) {
        String body = Fixtures.BODIES[random.nextInt(3)];
        double mu = Fixtures.mu(body);
        double periodRadius = Math.cbrt(mu * Math.pow(640 / (2 * Math.PI), 2));
        double farthest = body.equals(Fixtures.BODIES[2]) ? 1e12
                : body.equals(Fixtures.BODIES[1]) ? 6e7 : 1e9;
        // Half the draws low down, where burns cover large angles.
        double r = Fixtures.logUniform(random, periodRadius,
                random.nextBoolean() ? 4 * periodRadius : farthest);
        double circular = Math.sqrt(mu / r);
        Vector3 up = Fixtures.direction(random);
        Vector3 across = NodeAxes.unit(up.cross(Fixtures.direction(random)));
        double speed = circular * (random.nextInt(8) == 0 ? (random.nextBoolean() ? 0.2 : 2.5)
                : 0.2 + 2.3 * random.nextDouble());
        double climb = (random.nextDouble() - 0.5) * (random.nextBoolean() ? 0.2 : 2.9);
        Vector3 velocity = across.scale(speed * Math.cos(climb)).plus(up.scale(speed
                * Math.sin(climb)));
        StateVector atNode = new StateVector(up.scale(r), velocity);

        double ve = Fixtures.logUniform(random, 102, 98_000);
        double dv = Fixtures.logUniform(random, 0.01, Math.min(1.6 * ve, 1.5 * circular));
        double ratio = -Math.expm1(-dv / ve);
        double a0 = Fixtures.logUniform(random, 1.02e-3, 149 * Math.exp(-dv / ve));
        double seconds = ve * ratio / a0;
        double angle = seconds * Math.sqrt(mu / r) / r;
        if (angle > 0.5 || seconds > 18_000) {
            return null;
        }
        double leastRatio = Math.max(1.02, 1 / (1 - 1.1 * ratio) * 1.001);
        double masses = Fixtures.logUniform(random, leastRatio, 98);
        double dry = Fixtures.logUniform(random, 2, 1e6);
        double mass = dry * masses;
        Propulsion engine = new Propulsion(dry, a0 * mass, ve);
        double period = 2 * Math.PI * Math.sqrt(r / mu) * r;
        long time = (long) ((seconds + 1.01 + random.nextDouble() * period) * 1e6);
        Coast through = Coast.of(new AstroState(body, time, atNode), mu);
        if (!(through.at(0) instanceof CoastResult.Success start) || !start.accuracyGuaranteed()) {
            return null;
        }
        StateVector state = start.state().state();
        // The craft's own coast must be supported too.
        if (!(Coast.of(new AstroState(body, 0, state), mu).at(time)
                instanceof CoastResult.Success own) || !own.accuracyGuaranteed()) {
            return null;
        }
        StateVector back = Fixtures.coast(body, 0, state, time);
        NodeAxes axes = NodeAxes.of(back);
        ManoeuvreNode node = new ManoeuvreNode(time,
                axes.fromInertial(Fixtures.direction(random).scale(dv)));
        if (node.deltaV().norm() < 0.01) {
            return null;
        }
        // The period scale must be at least 630 s throughout the burn, before and after the node.
        Vector3 after = back.velocity().plus(node.inertial(back));
        for (int i = -8; i <= 8; i++) {
            StateVector from = i < 0 ? back : new StateVector(back.position(), after);
            double d = Fixtures.coast(body, time, from, time + (long) (i / 8.0 * seconds * 1e6))
                    .position().norm();
            if (2 * Math.PI * Math.sqrt(d / mu) * d < 630) {
                return null;
            }
        }
        Craft craft = new Craft(body, engine, new FlightState(0, state, mass - dry));
        return new Case(craft, node, back, seconds, angle);
    }

    /** Position and velocity misses at the end of the burn, or what went wrong. */
    record Outcome(String problem, double position, double velocity, double extra) {}

    static Outcome check(Case c) {
        PlanResult result = PLANNER.plan(c.craft(), List.of(c.node()));
        String what = c.craft() + " " + c.node() + " T=" + c.seconds() + " angle=" + c.angle();
        if (!(result instanceof PlanResult.Success success)) {
            return new Outcome(((PlanResult.Failure) result).reason() + " " + what, 0, 0, 0);
        }
        ManoeuvrePlan plan = success.plan();
        PlannedBurn burn = plan.burns().get(0);
        long end = burn.burn().end();
        double mu = Fixtures.mu(c.craft().body());
        Vector3 after = c.atNode().velocity().plus(c.node().inertial(c.atNode()));
        StateVector intended = Fixtures.coast(c.craft().body(), c.node().time(),
                new StateVector(c.atNode().position(), after), end);
        TrajectoryResult.Success flown = (TrajectoryResult.Success) plan.trajectory().at(end);
        double position = flown.state().state().position().minus(intended.position()).norm();
        double velocity = flown.state().state().velocity().minus(intended.velocity()).norm();
        double dv = c.node().deltaV().norm();
        double allowed = BurnFitter.propellantFor(c.craft().propulsion(),
                c.craft().state().propellant(), 1.03 * dv + 1e-4);
        String problem = null;
        if (position > 0.1 + 4e-12 * intended.position().norm()
                || velocity > 2e-5 + 4e-12 * intended.velocity().norm()) {
            problem = "miss " + position + " " + velocity;
        } else if (burn.propellantUsed() > allowed) {
            problem = "propellant " + burn.propellantUsed() / allowed;
        } else if (burn.burn().start() > c.node().time() + 1000
                || end < c.node().time() - 1000) {
            problem = "timing";
        } else if (!flown.accuracyGuaranteed() && guaranteeable(c)) {
            problem = "accuracy not guaranteed";
        } else if (!flown.state().equals(burn.predicted())) {
            problem = "prediction differs";
        }
        double extra = burn.propellantUsed()
                / BurnFitter.propellantFor(c.craft().propulsion(), c.craft().state().propellant(),
                        dv) - 1;
        return new Outcome(problem == null ? null : problem + " " + what, position, velocity,
                extra * Math.signum(mu));
    }

    /**
     * CORE-06 R7 guarantees no burn faster than 1e5 m/s or farther than 1e12 m, so R4 does not
     * ask for the flag beyond 99 km/s or 9.9e11 m.
     */
    private static boolean guaranteeable(Case c) {
        String body = c.craft().body();
        Vector3 after = c.atNode().velocity().plus(c.node().inertial(c.atNode()));
        for (int i = -16; i <= 16; i++) {
            long t = c.node().time() + (long) (i / 16.0 * c.seconds() * 1e6);
            StateVector from = i < 0 ? c.atNode()
                    : new StateVector(c.atNode().position(), after);
            StateVector s = Fixtures.coast(body, c.node().time(), from, t);
            if (s.velocity().norm() > 99_000 || s.position().norm() > 9.9e11) {
                return false;
            }
        }
        return true;
    }

    @Test
    void everyBurnInRangeSucceedsWithinTheLimits() {
        sweep(6_000, 1);
    }

    @Test
    @Tag("slow")
    void everyBurnInRangeSucceedsWithinTheLimitsInALongSweep() {
        for (long seed = 2; seed < 7; seed++) {
            sweep(20_000, seed);
        }
    }

    static void sweep(int wanted, long seed) {
        List<Case> cases = IntStream.range(0, 40 * wanted).parallel()
                .mapToObj(i -> draw(new Random(seed * 1_000_003 + i)))
                .filter(c -> c != null).limit(wanted).toList();
        assertEquals(wanted, cases.size());
        DoubleAccumulator position = new DoubleAccumulator(Math::max, 0);
        DoubleAccumulator velocity = new DoubleAccumulator(Math::max, 0);
        DoubleAccumulator extra = new DoubleAccumulator(Math::max, 0);
        List<String> problems = cases.parallelStream().map(c -> {
            Outcome o = check(c);
            position.accumulate(o.position() / (0.1 + 4e-12 * c.atNode().position().norm()));
            velocity.accumulate(o.velocity() / (2e-5 + 4e-12 * c.atNode().velocity().norm()));
            // Tiny burns are allowed 1e-4 m/s as well; report the relative excess of the rest.
            if (c.node().deltaV().norm() > 1) {
                extra.accumulate(o.extra());
            }
            return o.problem();
        }).filter(p -> p != null).toList();
        System.out.printf("burns: %d cases, %d problems; worst position %.3g and velocity %.3g "
                + "of their limits, extra propellant %.2f %%%n", wanted, problems.size(),
                position.get(), velocity.get(), 100 * extra.get());
        assertTrue(problems.isEmpty(), () -> problems.size() + " problems, first: "
                + problems.subList(0, Math.min(5, problems.size())));
    }
}
