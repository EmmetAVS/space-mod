package spacemod.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.function.LongFunction;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.sky.DisplayClock;

/** REGION-04 R5, keeping pace: a player's ticks as Minecraft's client makes them, without Minecraft. */
class PaceTest {
    private static final long TICK = 50_000;

    /** LivingEntity.aiStep and Player.travel in 1.21.1: a cut-off for small speeds, the move, then drag. */
    private static final class Player {
        final Pace pace = new Pace();
        Vector3 at = Vector3.ZERO;
        Vector3 velocity = Vector3.ZERO;

        void tick(LongFunction<Vector3> beside, long to, boolean fromSeat) {
            Vector3 own = pace.begin(velocity, beside, to, fromSeat);
            own = new Vector3(cut(own.x()), cut(own.y()), cut(own.z()));
            at = at.plus(own).plus(pace.step());
            own = new Vector3(own.x() * 0.91, own.y() * 0.6, own.z() * 0.91);
            velocity = own.plus(pace.step());
        }

        private static double cut(double speed) {
            return Math.abs(speed) < 0.003 ? 0 : speed;
        }
    }

    private static LongFunction<Vector3> moving(Vector3 metresPerSecond) {
        return t -> metresPerSecond.scale(t / 1e6);
    }

    @Test
    void staysBesideACraftForAMinuteAtAnySpeed() {
        for (double speed : new double[] {0, 0.0001, 0.01, 0.05, 0.1, 0.5, 2, 20, 50}) {
            Vector3 craft = new Vector3(speed * 0.6, speed * -0.48, speed * 0.64);
            Player player = new Player();
            // Just got up: whatever velocity Minecraft gives them then does not count.
            player.velocity = new Vector3(3, 1, 2);
            for (int tick = 1; tick <= 1200; tick++) {
                player.tick(moving(craft), tick * TICK, tick == 1);
            }
            assertEquals(0, player.at.minus(craft.scale(60)).norm(), 1e-6, "beside a craft at " + speed + " m/s");
        }
    }

    @Test
    void unevenTimeAndAStandingClockDoNotAddUp() {
        Vector3 craft = new Vector3(50, 0, 0);
        Player player = new Player();
        Random random = new Random(4);
        long t = TICK;
        for (int tick = 1; tick <= 1200; tick++) {
            if (tick > 1 && (tick < 300 || tick > 400)) {
                t += (long) (TICK * (0.9 + 0.2 * random.nextDouble()));
            }
            player.tick(moving(craft), t, tick == 1);
        }
        assertEquals(0, player.at.minus(craft.scale(t / 1e6)).norm(), 1e-6);
    }

    @Test
    void aTransferChangesNothingBesideTheCraft() {
        Player player = new Player();
        Vector3 before = new Vector3(4, 0, 1);
        for (int tick = 1; tick <= 20; tick++) {
            player.tick(moving(before), tick * TICK, tick == 1);
        }
        // Another frame, 30 m/s and some hundred metres away: the server says how much faster they are in it.
        Vector3 faster = new Vector3(-30, 7, 0);
        Vector3 shift = new Vector3(400, 20, -900);
        Vector3 start = player.at.plus(shift);
        player.at = start;
        player.velocity = player.velocity.plus(faster.scale(0.05));
        Vector3 after = before.plus(faster);
        for (int tick = 21; tick <= 1220; tick++) {
            player.tick(moving(after), tick * TICK, false);
        }
        assertEquals(0, player.at.minus(start).minus(after.scale(60)).norm(), 1e-6);
    }

    /**
     * A recentring as in the requester's session: the new origin is 1.3 m/s faster than the old, and the
     * client is some 100 ms behind the server. Their place is measured as the server sees it, which
     * holds what the client sent in the tick before.
     */
    @Test
    void staysBesideACraftThroughARecentring() {
        assertEquals(0, movedByARecentring(0, 0), 1e-3);
    }

    @Test
    void staysBesideACraftThroughARecentringWhenTheServersTicksComeLate() {
        for (int late = 1; late <= 4; late++) {
            assertEquals(0, movedByARecentring(late, 0), 0.1, late + " ticks late");
        }
    }

    /** R5's limit (CR-1): ticks up to 300 ms late before a transfer that changes the velocity by 1.33 m/s. */
    @Test
    void ticksThatComeUpTo300msLateLeaveAtMostTheLimit() {
        for (int late = 5; late <= 6; late++) {
            assertEquals(0, movedByARecentring(late, 0), 0.2, late + " ticks late");
        }
    }

    /** CORE-14: the clock runs to 2^62, far past where a double holds every microsecond. */
    @Test
    void staysBesideACraftAtTheClockLimit() {
        assertEquals(0, movedByARecentring((1L << 62) - 1200 * TICK, 0, 0), 1e-3);
    }

    /** Why the frame has to come in one message with the velocity. */
    @Test
    void aFrameThatComesLaterMovesThePlayer() {
        assertTrue(movedByARecentring(0, 3) > 0.15);
    }

    /**
     * @param serverLate how many of the server's ticks before the recentring arrive only with it
     * @param frameLate how many ticks after the new velocity the client learns the new frame
     */
    private static double movedByARecentring(int serverLate, int frameLate) {
        return movedByARecentring(0, serverLate, frameLate);
    }

    /** @param start the universe time of the states that the two coast from, one tick before the first */
    private static double movedByARecentring(long start, int serverLate, int frameLate) {
        LongFunction<AstroState> still = coasting(start, 0, 0, 0);
        LongFunction<AstroState> craft = coasting(start, 15, 20, -2);
        int recentred = 600;
        AstroState a = still.apply(start + recentred * TICK);
        AstroState b = craft.apply(start + recentred * TICK);
        LongFunction<AstroState> mean = coast(new AstroState(a.body(), a.t(), new StateVector(
                a.state().position().plus(b.state().position().minus(a.state().position()).scale(2.0 / 3)),
                a.state().velocity().plus(b.state().velocity().minus(a.state().velocity()).scale(2.0 / 3)))));
        LongFunction<Vector3> before = in(still, craft);
        LongFunction<Vector3> after = in(mean, craft);
        DisplayClock clock = new DisplayClock();
        Player player = new Player();
        Vector3 beside = null;
        for (int tick = 1; tick < 2 * recentred; tick++) {
            long now = start + tick * TICK;
            if (tick == recentred - 10) {
                beside = player.at.minus(before.apply(now));
            }
            if (tick == recentred) {
                player.at = player.at.plus(after.apply(now).minus(before.apply(now)));
                player.velocity = player.velocity.plus(player.pace.change(NativeAxes.toNative(
                        still.apply(now).state().velocity().minus(mean.apply(now).state().velocity())).scale(0.05)));
            }
            boolean held = tick < recentred && tick >= recentred - serverLate;
            clock.tick(held ? start + (recentred - serverLate) * TICK : now);
            if (tick == 1) {
                player.at = before.apply(clock.at(0));
            }
            player.tick(tick < recentred + frameLate ? before : after, clock.at(1), tick == 1);
        }
        long end = start + 2 * recentred * TICK;
        return player.at.minus(after.apply(end)).minus(beside).norm();
    }

    private static LongFunction<AstroState> coasting(long saved, double up, double ahead, double faster) {
        return coast(new AstroState(BodyCatalog.EARTH, saved, new StateVector(new Vector3(6771008.8 + up, ahead, 0),
                new Vector3(0, faster, 7672.6))));
    }

    private static LongFunction<AstroState> coast(AstroState from) {
        CoastingOrbit orbit = new CoastingOrbit(from, Bodies.CATALOG);
        return t -> ((CoastingOrbit.At) orbit.stateAt(t)).state();
    }

    private static LongFunction<Vector3> in(LongFunction<AstroState> origin, LongFunction<AstroState> thing) {
        return t -> new RegionFrame(Vector3.ZERO, origin.apply(t)).toNative(thing.apply(t)).position();
    }

    @Test
    void anotherCompanionChangesOnlyWhatTheyAreBrakedTowards() {
        Player player = new Player();
        for (int tick = 1; tick <= 20; tick++) {
            player.tick(moving(new Vector3(10, 0, 0)), tick * TICK, tick == 1);
        }
        assertEquals(10, player.velocity.x() * 20, 1e-9);
        LongFunction<Vector3> next = moving(new Vector3(-10, 0, 0));
        double last = 10;
        for (int tick = 21; tick <= 200; tick++) {
            player.tick(next, tick * TICK, false);
            double now = player.velocity.x() * 20;
            assertTrue(now <= last && last - now <= 20 * 0.09 + 0.06 + 1e-9, "from " + last + " to " + now);
            last = now;
        }
        assertEquals(-10, last, 1e-9);
        // Nothing beside them, or nothing known of it: at rest in the region, as in plain Minecraft.
        for (int tick = 201; tick <= 400; tick++) {
            player.tick(t -> null, tick * TICK, false);
        }
        assertEquals(0, player.velocity.norm(), 0);
    }
}
