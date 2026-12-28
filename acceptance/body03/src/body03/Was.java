package body03;

import body03.earlier.bodies.BodyCatalog;
import body03.earlier.events.EventSearch;
import body03.earlier.events.Subject;
import body03.earlier.flight.Burn;
import body03.earlier.flight.FlightPath;
import body03.earlier.flight.FlightState;
import body03.earlier.flight.Propulsion;
import body03.earlier.frames.AstroState;
import body03.earlier.motion.Coast;
import body03.earlier.motion.ExactPropagation;
import body03.earlier.motion.HopCoast;
import body03.earlier.orbit.KeplerPropagator;
import body03.earlier.orbit.StateVector;
import body03.earlier.orbit.Vector3;
import body03.earlier.trajectory.KeplerCoast;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Everything R7 fixes, as text, for one build. Doubles print so that different bits differ. */
@SuppressWarnings("deprecation")
final class Was {
    private Was() {}

    private static Vector3 v(double[] a, int i) {
        return new Vector3(a[i], a[i + 1], a[i + 2]);
    }

    private static StateVector sv(double[] a) {
        return new StateVector(v(a, 0), v(a, 3));
    }

    static List<String> coast(String body, double mu, double[] s, long anchor, long[] times) {
        List<String> out = new ArrayList<>();
        StateVector state = sv(s);
        AstroState at = new AstroState(body, anchor, state);
        Coast coast = Coast.of(at, mu);
        KeplerCoast trajectory = new KeplerCoast(new BodyCatalog(), at, false);
        for (long t : times) {
            out.add("coast " + coast.at(anchor + t));
            out.add("trajectory " + trajectory.at(anchor + t));
            out.add("exact " + ExactPropagation.propagate(state, mu, t));
            out.add("kepler " + new KeplerPropagator().propagate(state, mu, t / 1e6));
            if (t < 3_000_000_000_000_000L) {
                out.add("hop " + HopCoast.stateAt(at, mu, anchor + t));
            }
        }
        out.add("segment " + trajectory.segment(anchor + times[0]));
        // Each event also carries the reference body's own state about its parent, which R2 changes.
        // R7 covers the motion about the body: everything else, and the object's state, which is first.
        for (var e : new EventSearch(new BodyCatalog()).apsides(
                Subject.object(new UUID(0, 1), trajectory), anchor, anchor + 3 * 86_400_000_000L)) {
            out.add("apsis " + e.kind() + " " + e.instant() + " " + e.subjects() + " " + e.parameter() + " "
                + e.value() + " " + e.initial() + " " + e.states().get(0));
        }
        return out;
    }

    static List<String> flight(double mu, double[] s, double propellant, double[][] burns, long[] times) {
        List<Burn> list = new ArrayList<>();
        for (double[] b : burns) {
            list.add(new Burn((long) b[0], (long) b[1], b[2], v(b, 3), v(b, 6)));
        }
        FlightPath path = new FlightPath(mu, new Propulsion(1000, 3000, 3000),
            new FlightState(0, sv(s), propellant), list);
        List<String> out = new ArrayList<>();
        for (long t : times) {
            out.add("flight " + path.at(t));
        }
        out.add("dry " + path.propellantExhaustedAt());
        return out;
    }

    static List<String> axes(long t) {
        BodyCatalog c = new BodyCatalog();
        return List.of("sun " + c.axes(BodyCatalog.SUN, t), "earth " + c.axes(BodyCatalog.EARTH, t));
    }

    static String bodies() {
        return new BodyCatalog().bodies().toString();
    }
}
