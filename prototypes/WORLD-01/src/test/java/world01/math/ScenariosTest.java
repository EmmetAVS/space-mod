package world01.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import spacemod.orbit.Vector3;

class ScenariosTest {
    private static List<Scenarios.Plan> plans(double ground) {
        return Stream.concat(Scenarios.checks().stream(), Stream.of("still:5")).map(c -> c.split(":"))
                .map(p -> Scenarios.of(p[0], Double.parseDouble(p[1]), ground)).toList();
    }

    /** Otherwise a craft crosses the moment it is let go, or not, as the chunks happen to load. */
    @Test
    void everyCraftStartsOnItsOwnSideOfTheRule() {
        for (double ground : new double[] {0, 60, 130}) {
            for (Scenarios.Plan plan : plans(ground)) {
                plan.groups().stream().flatMap(List::stream).forEach(s -> assertEquals(plan.side(),
                        Rule.next(plan.side(), s.position().y() - Site.SEA_LEVEL,
                                Math.hypot(s.velocity().x(), s.velocity().z()), Rule.Limits.RMAP_5), plan.name()));
            }
        }
    }

    @Test
    void pairsAreThirtyMetresApartAndNobodySitsInACraftThatIsNotThere() {
        for (Scenarios.Plan plan : plans(60)) {
            for (List<SurfaceState> group : plan.groups()) {
                if (group.size() == 2) {
                    assertEquals(30, group.get(1).position().minus(group.get(0).position()).norm(), 1e-9);
                }
            }
            plan.seat().forEach(seat -> assertTrue(seat < plan.craft(), plan.name()));
        }
    }

    /** From 2.5 km at 250 m/s, and from the height a late crossing can have. */
    @Test
    void landingStopsAtItsHeightWithoutGoingBelow() {
        for (double[] start : new double[][] {{2400, -250}, {1500, -250}, {2400, -50}, {2400, -200}}) {
            double distance = start[0];
            Vector3 v = new Vector3(149.5, start[1], 0);
            double braking = Scenarios.braking(-v.y(), distance);
            for (int tick = 0; tick < 20 * 60; tick++) {
                v = Scenarios.land(distance, braking, v, 0.05);
                distance += v.y() * 0.05;
                assertTrue(distance > -1e-6, "below by " + distance);
            }
            assertEquals(0, distance, 1e-3);
            assertEquals(0, v.norm(), 1e-3);
        }
    }
}
