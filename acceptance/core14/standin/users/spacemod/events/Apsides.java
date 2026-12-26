package spacemod.events;

import java.math.BigDecimal;
import java.util.List;
import spacemod.trajectory.KeplerCoast;

/** CORE-14 R6 by the verifier, in front of core's class when the suite is validated. */
final class Apsides {
    static final BigDecimal MIN_ECCENTRICITY = new BigDecimal("1e-3");

    record Apsis(EventKind kind, long instant, double distance) {}

    private Apsides() {}

    static List<Apsis> in(KeplerCoast coast, long from, long to) {
        return coast.exact().apsides(from, to).stream()
            .map(a -> new Apsis(a.low() ? EventKind.PERIAPSIS : EventKind.APOAPSIS, a.instant(), a.distance())).toList();
    }
}
