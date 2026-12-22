package spacemod.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * The ceiling case of R3.4: late in a 30-day hop the computed positions of a Kepler coast jitter by
 * more than {@code 2^12 ε × maxDistance}, so {@code error} cannot cover them and the search's
 * guarantees are the limited ones of R3.4. {@code W} is measured from {@code at} alone, as the
 * acceptance criteria require, never from the implementation.
 */
class CeilingCaseTest {
    private static final BodyCatalog CATALOG = Orbits.CATALOG;
    private static final EventSearch SEARCH = new EventSearch(CATALOG);
    private static final long S = Orbits.S;
    private static final double EPS = 0x1p-53;

    private static Vector3 position(Trajectory t, long at) {
        return ((TrajectoryResult.Success) t.at(at)).state().state().position();
    }

    /** Largest second difference of the computed position over every microsecond of [from, to]. */
    private static double secondDifference(Trajectory t, long from, long to) {
        double worst = 0;
        Vector3 p0 = position(t, from);
        Vector3 p1 = position(t, from + 1);
        for (long x = from + 2; x <= to; x++) {
            Vector3 p2 = position(t, x);
            worst = Math.max(worst, p0.minus(p1.scale(2)).plus(p2).norm());
            p0 = p1;
            p1 = p2;
        }
        return worst;
    }

    /** An orbit with periapsis 380 km and apoapsis 420 km, starting at periapsis. */
    private static KeplerCoast orbit(double[] periodOut) {
        double rp = Orbits.R_EARTH + 380e3;
        double ra = Orbits.R_EARTH + 420e3;
        double a = (rp + ra) / 2;
        double v = Math.sqrt(Orbits.MU * (2 / rp - 1 / a));
        periodOut[0] = 2 * Math.PI * Math.sqrt(a * a * a / Orbits.MU);
        return Orbits.coast(new StateVector(new Vector3(rp, 0, 0), new Vector3(0, v, 0)), 0);
    }

    @Test
    void errorIsBetweenTheJitterOrTheCeilingAndTheCeiling() {
        double[] period = new double[1];
        KeplerCoast coast = orbit(period);
        long late = Math.round((29.0 * 86_400 / period[0]) * period[0] * 1e6);
        long from = late;
        long to = from + 20_000;
        Bound bound = coast.bound(from, to).orElseThrow();
        double ceiling = 4096 * EPS * bound.maxDistance();
        double jitter = secondDifference(coast, from, to);
        // R3.4 as amended: min(J, ceiling) <= error <= ceiling.
        assertTrue(bound.error() <= ceiling * (1 + 1e-12), "ceiling " + bound.error());
        assertTrue(bound.error() >= Math.min(jitter - 1.1e-12 * 9.0, ceiling) * (1 - 1e-12),
                "floor: error " + bound.error() + " jitter " + jitter + " ceiling " + ceiling);
    }

    /**
     * R3.4 "Crossings", near the apoapsis where the radius is flat to well below the jitter, so the
     * computed distance changes side many times: every excursion beyond W is found and every
     * reported instant has the threshold between d(t - 1) and d(t), widened by W.
     */
    @Test
    void crossingsOfAFlatApoapsisKeepTheLimitedGuaranteesOfTheCeilingCase() {
        double[] period = new double[1];
        KeplerCoast coast = orbit(period);
        Subject orbiter = Subject.object(Orbits.id(1), coast);
        Subject centre = Subject.body(CATALOG, BodyCatalog.EARTH);
        int hops = (int) Math.round(29.0 * 86_400 / period[0]);
        // The apoapsis is half an orbit after a periapsis; the grid rounds the period to hops of
        // 30 days, so search a window of 40 ms around the nominal instant and find the top inside.
        long nominal = Math.round((hops + 0.5) * period[0] * 1e6);
        long from = nominal - 20_000;
        long to = nominal + 20_000;
        double top = 0;
        double jitter = secondDifference(coast, from, to);
        List<Double> samples = new java.util.ArrayList<>();
        for (long t = from; t <= to; t++) {
            double d = position(coast, t).norm();
            samples.add(d);
            top = Math.max(top, d);
        }
        double w = jitter;
        // The slice is in the ceiling case: the second difference exceeds 2^12 eps |p| somewhere.
        assertTrue(w > 4096 * EPS * top, "not in the ceiling case: W " + w + " ceiling "
                + 4096 * EPS * top);
        int checkedThresholds = 0;
        int totalInstants = 0;
        for (int k = -8; k <= 8; k++) {
            double threshold = top + k * w / 4;
            EventSearch.Crossings result = SEARCH.crossings(orbiter, centre, threshold, from, to);
            assertEquals(EventSearch.End.COMPLETE, result.end());
            assertEquals(to, result.completeThrough());
            // (a) wherever |d - threshold| > W, the side implied by the reported changes is the
            // computed side of d.
            boolean side = result.insideAtStart();
            int next = 0;
            List<Long> instants = result.instants();
            for (long t = from; t <= to; t++) {
                while (next < instants.size() && instants.get(next) <= t) {
                    side = !side;
                    next++;
                }
                if (t == from) {
                    continue;
                }
                double d = samples.get((int) (t - from));
                if (Math.abs(d - threshold) > w) {
                    assertEquals(d <= threshold, side,
                            "side at " + t + " threshold offset " + (k * w / 4) + ", W " + w);
                }
            }
            // (b) each reported instant has the threshold between d(t - 1) and d(t), widened by W.
            for (long t : instants) {
                double before = samples.get((int) (t - 1 - from));
                double at = samples.get((int) (t - from));
                assertTrue(threshold >= Math.min(before, at) - w
                        && threshold <= Math.max(before, at) + w, "instant " + t);
            }
            totalInstants += instants.size();
            checkedThresholds++;
        }
        assertEquals(17, checkedThresholds);
        // The slice is not vacuous: with the threshold within the jitter of the top, there are
        // changes of side to check.
        assertTrue(totalInstants > 0, "no crossing at all in a slice that should have some");
    }

    /** Away from the ceiling case the exact statements still hold: a coarse sanity contrast. */
    @Test
    void earlyInAHopTheListEqualsTheComputedChangesOfSide() {
        double[] period = new double[1];
        KeplerCoast coast = orbit(period);
        Subject orbiter = Subject.object(Orbits.id(1), coast);
        Subject centre = Subject.body(CATALOG, BodyCatalog.EARTH);
        long nominal = Math.round(0.5 * period[0] * 1e6);
        long from = nominal - 20_000;
        long to = nominal + 20_000;
        double top = 0;
        for (long t = from; t <= to; t++) {
            top = Math.max(top, position(coast, t).norm());
        }
        for (int k = -4; k <= 4; k++) {
            double threshold = top + k * 1e-9;
            EventSearch.Crossings result = SEARCH.crossings(orbiter, centre, threshold, from, to);
            assertEquals(Reference.everyMicrosecond(CATALOG, coast, centre.trajectory(), threshold,
                    from, to), result.instants(), "offset " + k + " nm");
        }
    }
}
