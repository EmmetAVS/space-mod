package proto;

import java.util.*;
import java.util.function.LongFunction;
import spacemod.flight.*;
import spacemod.frames.AstroState;
import spacemod.motion.*;
import spacemod.orbit.*;

/** Search, fit both burns, fly them as one FlightPath, and measure the distance from the target. */
final class Rendezvous {
    record Trip(String name, double mu, double floor, LongFunction<StateVector> chaser, LongFunction<StateVector> target,
            double hours, double flight, int rev, Propulsion engine, double fuel) {}

    public static void main(String[] args) {
        double E = Windows.E, R = 6.4710088e6, a = 6.771e6;
        Propulsion small = new Propulsion(1000, 20000, 3000), big = new Propulsion(5000, 200000, 3400), weak = new Propulsion(5000, 5000, 3400);
        LongFunction<StateVector> leo = Windows.orbit(E, a, 0, 51.6, 0, 0, 0);
        for (Trip t : List.of(
                new Trip("LEO 400->420", E, R, leo, Windows.orbit(E, a + 2e4, 0, 51.6, 0, 0, 10), 24, 3, 1, small, 200),
                new Trip("same orbit 5 deg", E, R, leo, Windows.orbit(E, a, 0, 51.6, 0, 0, 5), 6, 12, 7, small, 200),
                new Trip("1 km ahead", E, R, leo, Windows.orbit(E, a, 0, 51.6, 0, 0, 0.00846), 3, 3, 1, small, 200),
                new Trip("5 deg planes", E, R, leo, Windows.orbit(E, a + 3e5, 0.01, 56.6, 0, 30, 40), 24, 3, 1, big, 15000),
                new Trip("LEO->GEO", E, R, Windows.orbit(E, a, 0, 0, 0, 0, 0), Windows.orbit(E, 4.2164e7, 0, 0, 0, 0, 200), 24, 12, 1, big, 15000),
                new Trip("LEO->GEO, weak engine", E, R, Windows.orbit(E, a, 0, 0, 0, 0, 0), Windows.orbit(E, 4.2164e7, 0, 0, 0, 0, 200), 24, 12, 1, weak, 15000),
                new Trip("e 0.7", E, R, Windows.orbit(E, 2.4e7, 0.7, 10, 0, 180, 0), Windows.orbit(E, 2e7, 0, 12, 0, 0, 80), 24, 16, 1, big, 15000),
                new Trip("Moon", Windows.M, 1.7374e6, Windows.orbit(Windows.M, 1.8374e6, 0, 90, 0, 0, 0), Windows.orbit(Windows.M, 1.7974e6, 0, 90, 0, 0, -30), 24, 4, 1, small, 200),
                new Trip("Sun Mars-like", Windows.S, 6.957e8, Windows.orbit(Windows.S, 1.495978707e11, 0.0167, 0, 0, 103, 0), Windows.orbit(Windows.S, 2.2794e11, 0.0934, 1.85, 49.6, 286.5, 19), 24 * 365 * 4, 24 * 500, 0, big, 30000))) {
            long H = 3_600_000_000L;
            Search s = new Search(t.mu, t.floor, t.chaser, t.target, H / 2, Math.round(t.hours * H), Math.round(t.flight * H), t.rev);
            Search.Found f = Arrays.stream(s.slices(8, 24, true)).filter(Objects::nonNull).min(Comparator.comparingDouble(Search.Found::cost)).orElseThrow();
            StateVector c = t.chaser.apply(f.departure()), g = t.target.apply(f.arrival());
            Vector3 d1 = f.leg().v1().minus(c.velocity()), d2 = g.velocity().minus(f.leg().v2());
            FlightState start = new FlightState(0, t.chaser.apply(0), t.fuel);
            BurnFit.Fit one = new BurnFit(t.mu, t.engine, start, new AstroState("b", f.departure(), new StateVector(c.position(), f.leg().v1())), d1).fit();
            if (one.failure() != null) { System.out.printf("%s: %.1f m/s, first burn: %s%n", t.name, f.cost(), one.failure()); continue; }
            FlightPath first = new FlightPath(t.mu, t.engine, start, List.of(one.burn()));
            FlightState mid = ((FlightResult.Success) first.at(one.burn().end())).state();
            // The second burn aims at the target's own path, so it also removes what the first left over.
            BurnFit.Fit two = new BurnFit(t.mu, t.engine, mid, new AstroState("b", f.arrival(), g), d2).fit();
            if (two.failure() != null) { System.out.printf("%s: %.1f m/s, second burn: %s%n", t.name, f.cost(), two.failure()); continue; }
            FlightPath path = new FlightPath(t.mu, t.engine, start, List.of(one.burn(), two.burn()));
            StringBuilder b = new StringBuilder();
            for (long later : new long[] {0, 5_400_000_000L}) {
                long at = two.burn().end() + later;
                StateVector p = ((FlightResult.Success) path.at(at)).state().state(), q = t.target.apply(at);
                b.append(String.format(" %.2e m %.2e m/s;", p.position().minus(q.position()).norm(), p.velocity().minus(q.velocity()).norm()));
            }
            double m0 = t.engine.dryMass() + t.fuel, used = one.propellant() + two.propellant();
            System.out.printf("%s: %.1f m/s (%.1f + %.1f), flown %.1f; burns %.2f s, %.2f s; at the end and 90 min later:%s%n", t.name, f.cost(), d1.norm(), d2.norm(),
                    t.engine.exhaustVelocity() * Math.log(m0 / (m0 - used)), (one.burn().end() - one.burn().start()) / 1e6, (two.burn().end() - two.burn().start()) / 1e6, b);
        }
    }
}
