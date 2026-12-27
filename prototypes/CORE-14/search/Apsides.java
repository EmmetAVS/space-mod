package spacemod.events;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Segment;
import spacemod.trajectory.TrajectoryResult;

/** CORE-14 prototype: apsides of an ellipse from the prepared orbit. Replaces the real class. */
final class Apsides {
    static final BigDecimal MIN_ECCENTRICITY = new BigDecimal("0.001");

    record Apsis(EventKind kind, long instant, double distance) {}

    static List<Apsis> in(KeplerCoast coast, long from, long to) {
        List<Apsis> out = new ArrayList<>();
        long s = coast.start();
        for (long i = coast.path.apsisIndex(from - s); coast.path.apsis(i) <= to - s; i++) {
            long t = coast.path.apsis(i) + s;
            if (t > from) {
                out.add(new Apsis(i % 2 == 0 ? EventKind.PERIAPSIS : EventKind.APOAPSIS, t,
                        i % 2 == 0 ? coast.path.periapsis() : coast.path.apoapsis()));
            }
        }
        return out;
    }
}
