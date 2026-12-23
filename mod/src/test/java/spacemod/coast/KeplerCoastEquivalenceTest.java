package spacemod.coast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.CoastingOrbit.At;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.TrajectoryResult;

/** CORE-07 R3.1: {@code KeplerCoast} returns bit for bit what {@code CoastingOrbit} returns. */
class KeplerCoastEquivalenceTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();
    private static final double MU = CATALOG.body(BodyCatalog.EARTH).mu();
    private static final long DAY = 86_400_000_000L;

    private static void assertBits(double expected, double actual, String what) {
        assertEquals(Double.doubleToRawLongBits(expected), Double.doubleToRawLongBits(actual), what);
    }

    @Test
    void sameStatesAtManyInstantsAcrossHops() {
        double rp = 6_771_000;
        double ra = 12_000_000;
        double a = (rp + ra) / 2;
        AstroState anchor = new AstroState(BodyCatalog.EARTH, 987_654_321L, new StateVector(
                new Vector3(0, rp * 0.6, rp * 0.8),
                new Vector3(-Math.sqrt(MU * (2 / rp - 1 / a)), 0, 0)));
        CoastingOrbit old = new CoastingOrbit(anchor, CATALOG);
        KeplerCoast now = new KeplerCoast(CATALOG, anchor, false);
        long[] offsets = {0, 1, 1_000_000, 30 * DAY - 1, 30 * DAY, 30 * DAY + 1, 60 * DAY,
                60 * DAY + 123, 95 * DAY, 400 * DAY + 7};
        for (long offset : offsets) {
            long t = anchor.t() + offset;
            AstroState expected = assertInstanceOf(At.class, old.stateAt(t)).state();
            TrajectoryResult.Success actual =
                    assertInstanceOf(TrajectoryResult.Success.class, now.at(t));
            assertEquals(expected.body(), actual.state().body());
            assertEquals(expected.t(), actual.state().t());
            for (int i = 0; i < 3; i++) {
                String where = "offset " + offset + " axis " + i;
                assertBits(c(expected.state().position(), i), c(actual.state().state().position(), i),
                        where + " position");
                assertBits(c(expected.state().velocity(), i), c(actual.state().state().velocity(), i),
                        where + " velocity");
            }
        }
        assertEquals(CoastingOrbit.HOP_MICROS, KeplerCoast.HOP_MICROS);
    }

    private static double c(Vector3 v, int i) {
        return i == 0 ? v.x() : i == 1 ? v.y() : v.z();
    }
}
