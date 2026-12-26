package spacemod.events;

import java.util.ArrayList;
import java.util.List;
import spacemod.orbit.PreparedCoast;
import spacemod.trajectory.KeplerCoast;

/**
 * Apsis times of a Kepler coast (CORE-07 R7 as replaced by CORE-14 R6).
 *
 * <p>There is one conic, that of the anchor's doubles taken as exact. {@link PreparedCoast} holds
 * its period and the time of its periapsis in double-double arithmetic, so the instant of an apsis
 * is as good after 100,000 years as at the start, for any eccentricity of at least 10⁻³. It
 * depends on the anchor and the number of the apsis only, never on the span asked for, so an apsis
 * is found exactly once however a span is divided.
 */
final class Apsides {
    /** Below this eccentricity a coast has no apsis events. */
    static final double MIN_ECCENTRICITY = 1e-3;

    record Apsis(EventKind kind, long instant, double distance) {}

    private Apsides() {}

    /**
     * The apsides of {@code coast} at instants in {@code (from, to]}, in time order, up to the
     * first instant without a state. All of them are returned: the list grows with the span over
     * the period, and a span too long for memory fails with an {@link OutOfMemoryError} rather than
     * with a shortened list.
     */
    static List<Apsis> in(KeplerCoast coast, long from, long to) {
        List<Apsis> out = new ArrayList<>();
        long start = coast.start();
        PreparedCoast conic = new PreparedCoast(coast.anchor().state(), coast.segment(start).mu());
        // False also for an anchor that has no conic, whose eccentricity is not a number.
        if (from >= to || !(conic.eccentricity() >= MIN_ECCENTRICITY)) {
            return out;
        }
        long index = conic.elliptic() ? conic.apsisBefore(start, from) : 0;
        while (true) {
            long instant = conic.apsis(start, index);
            if (instant > to || instant == Long.MAX_VALUE) {
                return out;
            }
            if (instant > from) {
                boolean periapsis = index % 2 == 0;
                // Once there is no state there never is one again. A periapsis without a state can
                // round to the last instant that still has one.
                if (periapsis && !conic.reachesPeriapsis()
                        || conic.at(start, instant).state() == null) {
                    return out;
                }
                out.add(new Apsis(periapsis ? EventKind.PERIAPSIS : EventKind.APOAPSIS, instant,
                        periapsis ? conic.periapsis() : conic.apoapsis()));
            }
            if (!conic.elliptic()) {
                return out;
            }
            index++;
        }
    }
}
